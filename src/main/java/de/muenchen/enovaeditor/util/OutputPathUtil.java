package de.muenchen.enovaeditor.util;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class OutputPathUtil {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private OutputPathUtil() {
    }

    public record OutputPaths(Path xmlPath, Path htmlPath) {
    }

    public static Path createOutputPath(Path inputPath, String extension) {
        return createOutputPath(inputPath, "", extension);
    }

    public static Path createOutputPath(
            Path inputPath,
            String fileNameSuffix,
            String extension
    ) {
        return createOutputPath(inputPath, fileNameSuffix, extension, Clock.systemDefaultZone());
    }

    public static Path createOutputPath(
            Path inputPath,
            String fileNameSuffix,
            String extension,
            Clock clock
    ) {
        Path basePath = createOutputBasePath(inputPath, fileNameSuffix, clock);

        return basePath.resolveSibling(
                basePath.getFileName() + extension
        );
    }

    public static OutputPaths createOutputPaths(
            Path inputPath,
            String fileNameSuffix
    ) {
        return createOutputPaths(inputPath, fileNameSuffix, Clock.systemDefaultZone());
    }

    public static OutputPaths createOutputPaths(
            Path inputPath,
            String fileNameSuffix,
            Clock clock
    ) {
        Path basePath = createOutputBasePath(inputPath, fileNameSuffix, clock);

        Path xmlPath = basePath.resolveSibling(
                basePath.getFileName() + ".xml"
        );

        Path htmlPath = basePath.resolveSibling(
                basePath.getFileName() + ".htm"
        );

        return new OutputPaths(xmlPath, htmlPath);
    }

    private static Path createOutputBasePath(
            Path inputPath,
            String fileNameSuffix,
            Clock clock
    ) {
        Path normalizedInputPath = inputPath.toAbsolutePath().normalize();

        Path outputDirectory = normalizedInputPath.getParent();

        String inputFileName = normalizedInputPath.getFileName().toString();

        String baseName = removeFileExtension(inputFileName);

        String timestamp = LocalDateTime.now(clock).format(TIMESTAMP_FORMAT);

        String suffixPart = fileNameSuffix.isBlank()
                ? ""
                : "-" + fileNameSuffix;

        String outputFileName =
                baseName
                        + suffixPart
                        + "-"
                        + timestamp;

        return outputDirectory.resolve(outputFileName);
    }

    private static String removeFileExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');

        if (lastDot <= 0) {
            return fileName;
        }

        return fileName.substring(0, lastDot);
    }
}
