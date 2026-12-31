<xsl:stylesheet
        version="3.0"
        xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
        xmlns:xs="http://www.w3.org/2001/XMLSchema"
        xmlns:tns="http://www.xjustiz.de"
        exclude-result-prefixes="xs">

    <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

    <!-- Entfernt reine Einrückungs-Whitespace-Knoten aus der Eingabe -->
    <xsl:strip-space elements="*"/>

    <!-- Standardregel: Gibt es für ein Element keine eigene Regel, wird es kopiert und seine Kinder werden weiterverarbeitet -->
    <xsl:mode on-no-match="shallow-copy"/>

    <!-- Steuert, ob eNoVA-Kommentare in die erzeugte XML geschrieben werden -->
    <xsl:param name="includeEnovaComments" select="true()"/>

    <!-- SchemaLocation der erzeugten Antwort -->
    <xsl:param name="schemaLocation"
               select="'http://www.xjustiz.de xjustiz_2900_dabag_3_3.xsd'"/>

    <!-- ========================================================= -->
    <!-- Eingabeparameter                                          -->
    <!-- ========================================================= -->

    <!-- Aktenzeichen, das aus dem Eingabefeld der Anwendung übergeben wird -->
    <xsl:param name="fileNumber"/>

    <!-- Eindeutige Nachrichten-ID, die von der Anwendung für jede Antwort neu erzeugt oder vom Aufrufer übergeben wird -->
    <xsl:param name="messageId"/>

    <!-- Erstellungszeitpunkt der Antwort (xs:dateTime); ohne Angabe der aktuelle Systemzeitpunkt -->
    <xsl:param name="createdAt" select="current-dateTime()"/>

    <!-- Name des ausgewählten Sachbearbeiters, der von der Anwendung übergeben wird -->
    <xsl:param name="caseworkerName"/>

    <!-- Datei-URI der Kontaktdaten, die die Anwendung verwendet (Benutzer- oder Installationsverzeichnis) -->
    <xsl:param name="caseworkersFile"/>

    <!-- Codes der ausgewählten Sachentscheidungen, die von der Anwendung übergeben wird -->
    <xsl:param name="decisionCodes"/>

    <!-- Hinweistexte zu den jeweils zugehörigen Fragen in der Reihenfolge der Sachentscheidungen -->
    <xsl:param name="requestHints"/>

    <!-- Produktname der Anwendung, der aus den internen Herstellerinformationen übergeben wird -->
    <xsl:param name="productName"/>

    <!-- Herstellername der Anwendung, der aus den internen Herstellerinformationen übergeben wird -->
    <xsl:param name="manufacturerName"/>

    <!-- Anwendungsversion, die aus der Maven-Projektversion übergeben wird -->
    <xsl:param name="version"/>


    <!-- ========================================================= -->
    <!-- Abgeleitete Werte                                         -->
    <!-- ========================================================= -->

    <!-- Ermittelt die nächste freie Rollennummer. Laut Schema ist die Nummer freier Text; gezählt werden nur ganze Zahlen,
         mit einer Nummer wie „K-4“ kann die neue Zahl nicht zusammenfallen. Verweise zählen mit: Zeigt einer auf eine Rolle,
         die im Ersuchen fehlt, darf er in der Antwort nicht plötzlich auf die Sachbearbeitung zeigen. -->
    <xsl:variable name="nextRoleNumber" as="xs:integer"
                  select="max(((//tns:verfahrensdaten/tns:beteiligung/tns:rolle/tns:rollennummer
                              | //tns:ref.rollennummer[not(*)])[. castable as xs:integer]/xs:integer(.), 0)) + 1"/>

    <!-- Ermittelt die nächste freie Beteiligtennummer -->
    <xsl:variable name="nextParticipantNumber" as="xs:integer"
                  select="max((//tns:verfahrensdaten/tns:beteiligung/tns:beteiligter/tns:beteiligtennummer[. castable as xs:integer]/xs:integer(.), 0)) + 1"/>


    <!-- Ermittelt alle Rollennummern der Eigentümer (057), Käufer (072), Gesetzlicher Vertreter (088) und Verkäufer (168) aus den Grunddaten -->
    <xsl:variable name="addresseeRoleNumbers"
                  select="/tns:nachricht.enova.entscheidung.2900003
                      /tns:grunddaten/tns:verfahrensdaten
                      /tns:beteiligung/tns:rolle
                      [tns:rollenbezeichnung/code = ('057', '072', '088', '168')]
                      /tns:rollennummer"/>


    <!-- Die Instanz der eigenen Behörde: die, auf die der Empfänger des Ersuchens verweist, sonst die mit dessen Namen,
         sonst die erste. Weitere Instanzen sind andere Stationen des Vorgangs und behalten ihren Namen. -->
    <xsl:variable name="ownInstance" as="element()?">
        <xsl:variable name="addressee"
                      select="/tns:nachricht.enova.entscheidung.2900003/tns:nachrichtenkopf/tns:empfaenger/tns:informationen"/>
        <xsl:variable name="instances"
                      select="/tns:nachricht.enova.entscheidung.2900003/tns:grunddaten/tns:verfahrensdaten/tns:instanzdaten"/>
        <xsl:sequence select="($instances[normalize-space(tns:instanznummer) = $addressee/tns:auswahl_verweisGrunddaten/tns:ref.instanznummer/normalize-space(.)],
                               $instances[tns:auswahl_instanzbehoerde/tns:sonstige/normalize-space(.) = $addressee/tns:auswahl_kommunikationspartner/tns:sonstige/normalize-space(.)],
                               $instances)[1]"/>
    </xsl:variable>


    <!-- ========================================================= -->
    <!-- externe Konfiguration                                     -->
    <!-- ========================================================= -->

    <!-- Liest den Absendernamen aus der externen sender-config.xml; Umlaute zusammengesetzt, wie DIN 91379 es verlangt -->
    <xsl:variable name="senderName"
                  select="normalize-unicode(normalize-space(doc('sender-config.xml')/sender/name))"/>

    <!-- Liest die Sachbearbeiter aus der von der Anwendung verwendeten caseworkers.xml -->
    <xsl:variable name="caseworkers" select="doc($caseworkersFile)"/>


    <!-- ========================================================= -->
    <!-- Root-Element                                              -->
    <!-- ========================================================= -->

    <!--
        Übernimmt das Root-Element der ursprünglichen XJustiz-Nachricht.
        Ist xsi:schemaLocation bereits vorhanden, wird der Wert ersetzt.
        Fehlt xsi:schemaLocation, wird das Attribut hinzugefügt.
        In beiden Fällen wird der in der XSLT konfigurierte Wert verwendet.
        Die benötigte xmlns:xsi-Deklaration wird bei Bedarf automatisch ergänzt.
        Alle übrigen Attribute und XML-Inhalte werden wie bisher verarbeitet.
    -->
    <xsl:template match="/tns:nachricht.enova.entscheidung.2900003"
                  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">

        <xsl:copy>

            <!-- Übernimmt alle Attribute außer der bisherigen schemaLocation -->
            <xsl:apply-templates select="@* except @xsi:schemaLocation"/>

            <!-- Setzt die in der XSLT konfigurierte schemaLocation -->
            <xsl:attribute name="xsi:schemaLocation"
                           select="$schemaLocation"/>

            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: xsi:schemaLocation wurde auf den in answer-transform.xsl konfigurierten Wert gesetzt</xsl:comment>
            </xsl:if>

            <!-- Verarbeitet alle weiteren XML-Inhalte wie bisher -->
            <xsl:apply-templates select="node()"/>

        </xsl:copy>

    </xsl:template>


    <!-- ========================================================= -->
    <!-- Nachrichtenkopf                                           -->
    <!-- ========================================================= -->

    <!-- Nachrichtenkopf: Übernimmt den Nachrichtenkopf ohne vorhandene Herstellerinformationen -->
    <xsl:template match="tns:nachrichtenkopf">
        <!-- Laut Schema folgen auf die Herstellerinformation nur noch Sendungspriorität und Vertraulichkeit -->
        <xsl:variable name="afterManufacturerInfo"
                      select="(tns:sendungsprioritaet | tns:auswahl_vertraulichkeit)[1]"/>
        <xsl:variable name="trailingNodes"
                      select="$afterManufacturerInfo | $afterManufacturerInfo/following-sibling::node()"/>

        <xsl:copy>

            <xsl:apply-templates select="@*"/>

            <!-- Ergänzt den Erstellungszeitpunkt, wenn das Ersuchen keinen enthält (laut Schema das erste Kindelement) -->
            <xsl:if test="not(tns:erstellungszeitpunkt)">
                <xsl:if test="$includeEnovaComments">
                    <xsl:comment>eNoVA: Erstellungszeitpunkt wurde ergänzt, weil das Ersuchen keinen enthält</xsl:comment>
                </xsl:if>
                <tns:erstellungszeitpunkt>
                    <xsl:value-of select="$createdAt"/>
                </tns:erstellungszeitpunkt>
            </xsl:if>

            <!-- Übernimmt alle Kindelemente vor der Herstellerinformation, ohne die alte Herstellerinformation -->
            <xsl:apply-templates select="(node() except $trailingNodes)[not(self::tns:herstellerinformation)]"/>

            <!-- Fügt die Herstellerinformationen der Anwendung an ihrer Schemaposition ein -->
            <xsl:call-template name="manufacturerInfo"/>

            <!-- Übernimmt Sendungspriorität und Vertraulichkeit hinter der Herstellerinformation -->
            <xsl:apply-templates select="$trailingNodes[not(self::tns:herstellerinformation)]"/>

        </xsl:copy>
    </xsl:template>

    <!-- ========================================================= -->
    <!-- Regeln für die Inhalte des Nachrichtenkopfs               -->
    <!-- ========================================================= -->

    <!-- Erstellungszeitpunkt: Ersetzt den vorhandenen Wert durch den übergebenen oder den aktuellen Zeitpunkt -->
    <xsl:template match="tns:nachrichtenkopf/tns:erstellungszeitpunkt">
        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Erstellungszeitpunkt wurde durch den Zeitpunkt der Antworterstellung ersetzt</xsl:comment>
        </xsl:if>
        <xsl:copy>
            <xsl:value-of select="$createdAt"/>
        </xsl:copy>
    </xsl:template>


    <!-- Absender: Wird vollständig neu aufgebaut. Alles, was zum bisherigen Absender gehört (Gerichtscode, Routing-Information,
         Verweis), würde sonst auf ihn statt auf die eigene Behörde zeigen. -->
    <xsl:template match="tns:nachrichtenkopf/tns:absender/tns:informationen">
        <xsl:copy>
            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: Kommunikationspartner wurde durch den Wert aus sender-config.xml ersetzt</xsl:comment>
            </xsl:if>
            <tns:auswahl_kommunikationspartner>
                <tns:sonstige>
                    <xsl:value-of select="$senderName"/>
                </tns:sonstige>
            </tns:auswahl_kommunikationspartner>
            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: Der Verweis zeigt auf die ergänzte Beteiligung der Sachbearbeitung (nächste freie Rollennummer)</xsl:comment>
            </xsl:if>
            <tns:auswahl_verweisGrunddaten>
                <tns:ref.rollennummer>
                    <tns:ref.rollennummer>
                        <xsl:value-of select="$nextRoleNumber"/>
                    </tns:ref.rollennummer>
                </tns:ref.rollennummer>
            </tns:auswahl_verweisGrunddaten>
        </xsl:copy>
    </xsl:template>

    <!-- Aktenzeichen: Ersetzt das vorhandene Aktenzeichen durch den Wert aus dem Eingabefeld -->
    <xsl:template match="tns:nachrichtenkopf/tns:absender/tns:aktenzeichen">
        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Aktenzeichen wurde durch den Wert aus dem Eingabefeld ersetzt</xsl:comment>
        </xsl:if>
        <xsl:copy>
            <xsl:value-of select="$fileNumber"/>
        </xsl:copy>
    </xsl:template>


    <!-- Nachrichten-ID: Ersetzt die vorhandene ID durch eine neu erzeugte eindeutige Nachrichten-ID -->
    <xsl:template match="tns:nachrichtenkopf/tns:absender/tns:eigeneNachrichtenID">
        <!-- Aktenzeichen: Ergänzt das Aktenzeichen aus dem Eingabefeld, wenn das Ersuchen keines enthält (Reihenfolge laut Schema vor eigeneNachrichtenID) -->
        <xsl:if test="not(../tns:aktenzeichen)">
            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: Aktenzeichen wurde mit dem Wert aus dem Eingabefeld ergänzt</xsl:comment>
            </xsl:if>
            <tns:aktenzeichen>
                <xsl:value-of select="$fileNumber"/>
            </tns:aktenzeichen>
        </xsl:if>
        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Nachrichten-ID wurde durch eine von der Anwendung neu erzeugte eindeutige Nachrichten-ID ersetzt</xsl:comment>
        </xsl:if>
        <xsl:copy>
            <xsl:value-of select="$messageId"/>
        </xsl:copy>
    </xsl:template>

    <!-- Absender ohne Nachrichten-ID (schemawidriges Ersuchen): Ergänzt Aktenzeichen und Nachrichten-ID am Ende, wie es das Schema verlangt -->
    <xsl:template match="tns:nachrichtenkopf/tns:absender[not(tns:eigeneNachrichtenID)]">
        <xsl:copy>
            <xsl:apply-templates select="@* | node()"/>
            <xsl:if test="not(tns:aktenzeichen)">
                <xsl:if test="$includeEnovaComments">
                    <xsl:comment>eNoVA: Aktenzeichen wurde mit dem Wert aus dem Eingabefeld ergänzt</xsl:comment>
                </xsl:if>
                <tns:aktenzeichen>
                    <xsl:value-of select="$fileNumber"/>
                </tns:aktenzeichen>
            </xsl:if>
            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: Nachrichten-ID wurde ergänzt, weil das Ersuchen keine eigeneNachrichtenID enthält</xsl:comment>
            </xsl:if>
            <tns:eigeneNachrichtenID>
                <xsl:value-of select="$messageId"/>
            </tns:eigeneNachrichtenID>
        </xsl:copy>
    </xsl:template>

    <!-- Empfänger: Übernimmt die Daten des ursprünglichen Absenders und wandelt dessen Aktenzeichen in die Empfängerstruktur um -->
    <xsl:template match="tns:nachrichtenkopf/tns:empfaenger">
        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Empfängerdaten wurden aus den Daten des ursprünglichen Absenders übernommen</xsl:comment>
        </xsl:if>
        <xsl:copy>
            <!-- Übernimmt alle Kindelemente des ursprünglichen Absenders außer dem Aktenzeichen -->
            <xsl:copy-of select="../tns:absender/node()[not(self::tns:aktenzeichen or self::tns:eigeneNachrichtenID)]"/>

            <!-- Übernimmt das Aktenzeichen des ursprünglichen Absenders in die Empfängerstruktur; ohne (oder mit leerem) Aktenzeichen: unbekannt -->
            <xsl:choose>
                <xsl:when test="normalize-space(../tns:absender/tns:aktenzeichen) != ''">
                    <xsl:if test="$includeEnovaComments">
                        <xsl:comment>eNoVA: Empfänger-Aktenzeichen wurde aus dem Aktenzeichen des ursprünglichen Absenders übernommen</xsl:comment>
                    </xsl:if>
                    <tns:auswahl_aktenzeichen>
                        <tns:aktenzeichen.freitext>
                            <xsl:value-of select="../tns:absender/tns:aktenzeichen"/>
                        </tns:aktenzeichen.freitext>
                    </tns:auswahl_aktenzeichen>
                </xsl:when>
                <xsl:otherwise>
                    <xsl:if test="$includeEnovaComments">
                        <xsl:comment>eNoVA: Empfänger-Aktenzeichen ist unbekannt, da das Ersuchen kein oder ein leeres Absender-Aktenzeichen enthält</xsl:comment>
                    </xsl:if>
                    <tns:auswahl_aktenzeichen>
                        <tns:aktenzeichen.unbekannt>true</tns:aktenzeichen.unbekannt>
                    </tns:auswahl_aktenzeichen>
                </xsl:otherwise>
            </xsl:choose>
			
			<!-- Übernimmt die Nachrichten-ID des ursprünglichen Absenders in die Empfängerstruktur -->
            <!-- Ohne (oder mit leerer) ID im Ersuchen entfällt das optionale Element; leer lehnt das Schema es ab -->
            <xsl:if test="normalize-space(../tns:absender/tns:eigeneNachrichtenID) != ''">
                <xsl:if test="$includeEnovaComments">
                    <xsl:comment>eNoVA: Nachrichten-ID wurde aus der eigenenNachrichtenID des ursprünglichen Absenders übernommen</xsl:comment>
                </xsl:if>
                <tns:fremdeNachrichtenID>
                    <xsl:value-of select="normalize-space(../tns:absender/tns:eigeneNachrichtenID)"/>
                </tns:fremdeNachrichtenID>
            </xsl:if>
        </xsl:copy>
    </xsl:template>

    <!-- Herstellerinformationen: Fügt die internen Herstellerdaten der Anwendung hinzu -->
    <xsl:template name="manufacturerInfo">
        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Herstellerinformationen wurden aus den internen Herstellerinformationen der Anwendung übernommen</xsl:comment>
        </xsl:if>
        <tns:herstellerinformation>
            <tns:nameDesProdukts>
                <xsl:value-of select="$productName"/>
            </tns:nameDesProdukts>

            <tns:herstellerDesProdukts>
                <xsl:value-of select="$manufacturerName"/>
            </tns:herstellerDesProdukts>

            <tns:version>
                <xsl:value-of select="$version"/>
            </tns:version>
        </tns:herstellerinformation>
    </xsl:template>


    <!-- ========================================================= -->
    <!-- Grunddaten                                                -->
    <!-- ========================================================= -->

    <!-- Eigene Instanzbehörde: Ersetzt die bisherige Behördenbezeichnung durch den konfigurierten Absendernamen -->
    <xsl:template match="tns:grunddaten/tns:verfahrensdaten/tns:instanzdaten[. is $ownInstance]/tns:auswahl_instanzbehoerde/tns:sonstige">
        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Instanzbehörde wurde durch den Wert aus sender-config.xml ersetzt</xsl:comment>
        </xsl:if>
        <xsl:copy>
            <xsl:value-of select="$senderName"/>
        </xsl:copy>
    </xsl:template>

    <!-- Sachbearbeitung: Beteiligung des ausgewählten Kontakts, auf die der Absender der Antwort verweist -->
    <xsl:template name="caseworkerParticipation">

        <!-- Wählt den in der Anwendung ausgewählten Sachbearbeiter aus -->
        <xsl:variable name="selectedCaseworker" select="$caseworkers/caseworkers/entry[@name = $caseworkerName]"/>

        <!-- Bricht ab, wenn der ausgewählte Sachbearbeiter nicht mehr in den Kontaktdaten enthalten ist -->
        <xsl:if test="empty($selectedCaseworker)">
            <xsl:sequence select="error(
                    QName('urn:enova-editor', 'enova:kontaktFehlt'),
                    'Der ausgewählte Kontakt „' || $caseworkerName || '“ ist in den Kontaktdaten nicht mehr vorhanden. '
                    || 'Bitte starten Sie den eNoVA-Editor neu und wählen Sie den Kontakt erneut aus.')"/>
        </xsl:if>

        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Beteiligung wurde für den ausgewählten Sachbearbeiter aus den Kontaktdaten (caseworkers.xml) ergänzt; Rollen- und Beteiligtennummer wurden als nächste freie Nummern aus den vorhandenen Verfahrensdaten ermittelt</xsl:comment>
        </xsl:if>

        <!-- Fügt den ausgewählten Sachbearbeiter als neue Beteiligung hinzu -->
        <tns:beteiligung>

            <tns:rolle>
                <tns:rollennummer>
                    <xsl:value-of select="$nextRoleNumber"/>
                </tns:rollennummer>

                <tns:rollenbezeichnung listVersionID="3.5">
                    <code>212</code>
                </tns:rollenbezeichnung>
            </tns:rolle>

            <tns:beteiligter>
                <tns:beteiligtennummer>
                    <xsl:value-of select="$nextParticipantNumber"/>
                </tns:beteiligtennummer>

                <!-- Übernimmt die Daten des ausgewählten Sachbearbeiters -->
                <xsl:apply-templates select="$selectedCaseworker/tns:auswahl_beteiligter" mode="contact"/>
            </tns:beteiligter>

        </tns:beteiligung>
    </xsl:template>

    <!-- Kontaktdaten: unverändert bis auf zerlegte Umlaute (etwa aus macOS), die zusammengesetzt werden, wie DIN 91379 es verlangt -->
    <xsl:mode name="contact" on-no-match="shallow-copy"/>

    <xsl:template match="text()" mode="contact">
        <xsl:value-of select="normalize-unicode(.)"/>
    </xsl:template>

    <!-- Verfahrensdaten sind laut Schema optional; ohne sie würde die Antwort keine Sachbearbeitung nennen -->
    <xsl:template match="tns:grunddaten[not(tns:verfahrensdaten)]">
        <xsl:copy>
            <xsl:apply-templates select="@* | node()"/>
            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: Verfahrensdaten wurden ergänzt, weil das Ersuchen keine enthält</xsl:comment>
            </xsl:if>
            <tns:verfahrensdaten>
                <xsl:call-template name="caseworkerParticipation"/>
            </tns:verfahrensdaten>
        </xsl:copy>
    </xsl:template>

    <xsl:template match="tns:grunddaten/tns:verfahrensdaten">

        <!-- Laut Schema stehen Termine hinter den Beteiligungen; die neue Beteiligung wird davor eingefügt -->
        <xsl:variable name="firstAppointment" select="tns:terminsdaten[1]"/>
        <xsl:variable name="trailingNodes"
                      select="$firstAppointment | $firstAppointment/following-sibling::node()"/>

        <xsl:copy>

            <!-- Übernimmt alle vorhandenen Inhalte der Verfahrensdaten vor den Terminen -->
            <xsl:apply-templates select="@* | (node() except $trailingNodes)"/>

            <xsl:call-template name="caseworkerParticipation"/>

            <!-- Übernimmt die vorhandenen Termine hinter der neuen Beteiligung -->
            <xsl:apply-templates select="$trailingNodes"/>

        </xsl:copy>
    </xsl:template>


    <!-- ========================================================= -->
    <!-- Schriftgutobjekte                                         -->
    <!-- ========================================================= -->

    <!-- Ersetzt den gesamten Schriftgutobjekte-Bereich aus der Eingabe-XML durch den Inhalt der externen schriftgutobjekte.xml -->
    <xsl:template match="tns:schriftgutobjekte">

        <xsl:if test="$includeEnovaComments">
            <xsl:comment>eNoVA: Schriftgutobjekte wurden durch den Inhalt aus schriftgutobjekte.xml ersetzt</xsl:comment>
        </xsl:if>

        <xsl:copy-of select="doc('schriftgutobjekte.xml')/tns:schriftgutobjekte"/>

    </xsl:template>


    <!-- ========================================================= -->
    <!-- Fachdaten                                                 -->
    <!-- ========================================================= -->

    <!-- Sachentscheidung: Ersetzt das Ersuchen durch die ausgewählten Sachentscheidungen und ergänzt alle Käufer und Verkäufer als Adressaten -->
    <xsl:template match="tns:fachdaten/tns:auswahl_GegenstandDerNachricht/tns:ersuchenSachentscheidung[1]">
        <xsl:for-each select="$decisionCodes">
            <xsl:variable name="decisionPosition" select="position()"/>
            <xsl:if test="$includeEnovaComments">
                <xsl:comment>eNoVA: Ersuchen um Sachentscheidung wurde durch die zugehörige ausgewählte Sachentscheidung ersetzt</xsl:comment>
            </xsl:if>

            <tns:sachentscheidung>
                <tns:sachentscheidung listVersionID="1.1">
                    <code>
                        <xsl:value-of select="."/>
                    </code>
                </tns:sachentscheidung>
                <tns:hinweise_sonstige>
                    <xsl:value-of select="$requestHints[$decisionPosition]"/>
                </tns:hinweise_sonstige>

                <xsl:if test="$includeEnovaComments and exists($addresseeRoleNumbers)">
                    <xsl:comment>eNoVA: Alle Käufer und Verkäufer wurden anhand ihrer Rollennummern als Adressaten der Sachentscheidung referenziert</xsl:comment>
                </xsl:if>

                <!-- Referenziert alle Käufer und Verkäufer -->
                <xsl:for-each select="$addresseeRoleNumbers">
                    <tns:adressatDerSachentscheidung>
                        <tns:ref.rollennummer>
                            <xsl:value-of select="."/>
                        </tns:ref.rollennummer>
                    </tns:adressatDerSachentscheidung>
                </xsl:for-each>
            </tns:sachentscheidung>
        </xsl:for-each>
    </xsl:template>

    <!-- Weitere Ersuchen werden nicht übernommen; ihre Fragen können im Formular entfernt worden sein. -->
    <xsl:template match="tns:fachdaten/tns:auswahl_GegenstandDerNachricht/tns:ersuchenSachentscheidung[position() > 1]"/>

    <!-- Sachentscheidungen aus der Eingabe werden nie übernommen; die Antwort enthält nur die im Formular ausgewählten Entscheidungen. -->
    <xsl:template match="tns:fachdaten//tns:sachentscheidung"/>

</xsl:stylesheet>
