package org.diskium.management;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;
import org.diskium.Diskium;
import org.diskium.MultiplatformLogger;
import org.diskium.utils.FileUtils;

public class LogsManagement {

    private static final File logsDir =
            new File(Diskium.getInstance().getDataFolder().getParentFile().getParentFile(), "logs");

    /**
      * Lists archived logs selected by the date filter and appends {@code latest.log} regardless of
      * the supplied bounds.
      *
      * @param startDate the start bound passed to the archive filter, or {@code null}
      * @param endDate the end bound passed to the archive filter, or {@code null}
      * @return selected paths, or an empty array if the logs directory cannot be listed
      */
    public static File[] getLogs(LocalDate startDate, LocalDate endDate) {
        File[] logs = logsDir.listFiles((_, s) -> s.endsWith(".log.gz"));
        if (logs != null) {
            List<File> logsList = new ArrayList<>(Arrays.asList(logs));

            if (startDate != null || endDate != null) {
                logsList = filter(logsList, startDate, endDate);
            }

            if (endDate == null || endDate.isEqual(LocalDate.now())) {
                File latest = getLatestLog();

                if (latest != null) {
                    logsList.add(latest);
                }
            }

            return logsList.toArray(File[]::new);
        }

        return new File[0];
    }

    /**
      * Attempts to delete or queue deletion of the paths returned by {@link #getLogs}. Individual
      * deletion results are ignored.
      *
      * @param start the start bound passed to log selection, or {@code null}
      * @param end the end bound passed to log selection, or {@code null}
      * @return always {@code true} when the method completes normally
      */
    public static boolean delete(LocalDate start, LocalDate end) {
        boolean buffer = true;
        File[] logs = getLogs(start, end);

        for (File log : logs) {
            buffer &= FileUtils.safeDel(log, FileUtils.DelSpecifier.LOGS);
        }

        return buffer;
    }

    /**
      * Searches through all logs (including the latest) for a keyword.
      *
      * @param keyword A keyword being searched for.
      * @return A {@code Map<File, Integer>} containing a log file with a number of occurrences.
      */
    public static Map<File, Integer> search(String keyword) {
        List<File> logs = new ArrayList<>(Arrays.stream(getLogs(null, null)).toList());
        Map<File, Integer> map = new HashMap<>();

        for (File log : logs) {
            try {
                if (log.getName().equals("latest.log")) {
                    map.put(log, searchLog(Files.readString(log.toPath()), keyword));
                } else {
                    try (FileInputStream fis = new FileInputStream(log);
                            GZIPInputStream gzip = new GZIPInputStream(fis)) {
                        String unzipped = new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
                        map.put(log, searchLog(unzipped, keyword));
                    }
                }
            } catch (ZipException e) {
                MultiplatformLogger.error("Cannot unzip file " + log.getName());
            } catch (IOException e) {
                MultiplatformLogger.error("Something went wrong while searching in logs.", e);
            }
        }
        return map;
    }

    /**
      * Gets the latest log.
      *
      * @return The latest log, or {@code null} if it doesn't exist.
      */
    private static File getLatestLog() {
        File latest =
                new File(logsDir, "latest.log");
        if (latest.exists() && latest.isFile()) {
            return latest;
        }

        return null;
    }

    /**
      * Search for a keyword in an unzipped text content.
      *
      * @param unzipped The files text content.
      * @param keyword A keyword being searched for.
      * @return Number of occurrences.
      */
    private static int searchLog(String unzipped, String keyword) {
        int count = 0;
        int index = 0;
        while ((index = unzipped.indexOf(keyword, index)) != -1) {
            count++;
            index += keyword.length();
        }
        return count;
    }

    /**
      * Searches for all logs between two dates.
      *
      * @param original All log files.
      * @param start Lower date boundary, or {@code null} for no lower limit.
      * @param end Upper date boundary, or {@code null} for no upper limit.
      * @return List of files of logs between both dates.
      */
    private static List<File> filter(List<File> original, LocalDate start, LocalDate end) {
        List<File> list = new ArrayList<>();
        for (File i : original) {
            if (supposedToAdd(i, start, end)) {
                list.add(i);
            }
        }
        return list;
    }

    /**
      * Checks, if a given log is between both dates.
      *
      * @param file A log file.
      * @param start Lower date boundary, or {@code null} for no lower limit.
      * @param end Upper date boundary, or {@code null} for no upper limit.
      * @return Whether the log is between those two days.
      */
    private static boolean supposedToAdd(File file, LocalDate start, LocalDate end) {
        String name = file.getName();
        if (name.length() < 10) {
            return false;
        }

        LocalDate fileDate;
        try {
            fileDate = LocalDate.parse(name.substring(0, 10));
        } catch (DateTimeParseException e) {
            return false;
        }

        if (start == null) {
            return fileDate.isBefore(end);
        }
        if (end == null) {
            return fileDate.isAfter(start);
        }
        return fileDate.isAfter(start)
                && fileDate.isBefore(end);
    }
}
