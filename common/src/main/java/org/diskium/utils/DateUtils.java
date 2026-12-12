package org.diskium.utils;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import org.diskium.MultiplatformLogger;

public class DateUtils {

    private static final String DEFAULT_DATE_FORMAT = "yyyy-mm-dd";
    private static final DateTimeFormatter DEFAULT_FORMATTER = createFormatter(DEFAULT_DATE_FORMAT);
    private static volatile DateTimeFormatter dateFormatter = DEFAULT_FORMATTER;

    /**
      * Sets the configured date format, falling back to the default for invalid values.
      *
      * @param s Date format to be set.
      */
    public static void setDateFormat(String s) {
        DateTimeFormatter formatter = validateFormatter(s);
        if (formatter == null) {
            MultiplatformLogger.warn("Invalid or missing date-format in config. Using " + DEFAULT_DATE_FORMAT);
            dateFormatter = DEFAULT_FORMATTER;
        } else {
            dateFormatter = formatter;
        }
    }

    /**
     * Checks that non-null bounds are valid dates in the configured format and that the start does
     * not follow the end.
      *
      * @param start the lower date bound, or {@code null} for no lower limit
      * @param end the upper date bound, or {@code null} for no upper limit
      * @return {@code true} if both supplied dates are valid and ordered
      */
    public static boolean isValidDate(String start, String end) {
        try {
            LocalDate parsedStart = start == null ? null : parse(start);
            LocalDate parsedEnd = end == null ? null : parse(end);

            return (start == null || parsedStart != null)
                    && (end == null || parsedEnd != null)
                    && (parsedStart == null || parsedEnd == null || !parsedStart.isAfter(parsedEnd));
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    /**
      * Checks whether a pattern can format and parse a complete date.
      *
      * @param date the pattern to inspect
      * @return {@code true} if the pattern has the required date fields and can round-trip a date
      */
    public static boolean isValidString(String date) {
        return validateFormatter(date) != null;
    }

    private static DateTimeFormatter validateFormatter(String pattern) {
        if (pattern == null
                || pattern.chars().filter(c -> c == 'd').count() != 2
                || pattern.chars().filter(c -> c == 'm').count() != 2
                || pattern.chars().filter(c -> c == 'y').count() != 4) {
            return null;
        }

        try {
            DateTimeFormatter formatter = createFormatter(pattern);
            LocalDate sample = LocalDate.of(2026, 12, 12);
            return sample.equals(LocalDate.parse(formatter.format(sample), formatter)) ? formatter : null;
        } catch (IllegalArgumentException | DateTimeException e) {
            return null;
        }
    }

    private static DateTimeFormatter createFormatter(String pattern) {
        return DateTimeFormatter.ofPattern(pattern.replace("yyyy", "uuuu").replace("mm", "MM"))
                .withResolverStyle(ResolverStyle.STRICT);
    }

    /**
      * Parses the date by using date format.
      *
      * @param s String value of the date to be parsed.
      * @return Parsed date or null, if it couldn't be parsed (that also logs as error).
      */
    public static LocalDate parse(String s) {
        try {
            return LocalDate.parse(s, dateFormatter);
        } catch (DateTimeParseException e) {
            MultiplatformLogger.error("Can't parse date: " + s);
            return null;
        }
    }
}
