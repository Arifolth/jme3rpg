/**
 *     ANJRpg - an open source Role Playing Game written in Java.
 *     Copyright (C) 2014 - 2026 Alexander Nilov
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package ru.arifolth.anjrpg.utils.cli;

import java.util.EnumSet;

/**
 * Turns raw command line tokens into a validated {@link ConversionSettings}.
 *
 * <p>Both {@code --option value} and {@code --option=value} forms are accepted,
 * as well as the short single-dash aliases. Each resolved token is handed over
 * to the matching {@link CommandLineOption}, which owns the value processing
 * logic. This class only tokenizes and enforces the generic option contract
 * (missing values, duplicates, unknown flags).</p>
 */
public final class CommandLineParser {
    private static final String LONG_OPTION_PREFIX = "--";
    private static final String SHORT_OPTION_PREFIX = "-";
    private static final String VALUE_SEPARATOR = "=";

    /**
     * Parses the supplied command line arguments.
     *
     * @param args the raw arguments as passed to {@code main}
     * @return the settings described by the arguments
     * @throws CommandLineException if an option is unknown, malformed or a
     *                              required option is missing
     */
    public ConversionSettings parse(String... args) {
        ConversionSettings settings = new ConversionSettings();
        EnumSet<CommandLineOption> seen = EnumSet.noneOf(CommandLineOption.class);
        int index = 0;

        while (index < args.length) {
            String token = args[index++];
            CommandLineOption option = resolveOption(token);

            if (!seen.add(option)) {
                throw new CommandLineException("Option --" + option.getLongName() + " may be specified only once.");
            }

            String value = extractValue(token);
            if (value == null && option.isValueRequired()) {
                if (index >= args.length) {
                    throw new CommandLineException("Missing value for --" + option.getLongName() + ".");
                }
                value = args[index++];
            }
            if (value != null && !option.isValueRequired()) {
                throw new CommandLineException("Option --" + option.getLongName() + " does not take a value.");
            }
            if (option.isValueRequired() && value.isEmpty()) {
                throw new CommandLineException("Empty value for --" + option.getLongName() + ".");
            }

            option.process(settings, value);

            if (settings.isHelpRequested()) {
                return settings;
            }
        }

        settings.validate();
        return settings;
    }

    private static CommandLineOption resolveOption(String token) {
        CommandLineOption option = null;
        if (token.startsWith(LONG_OPTION_PREFIX)) {
            option = CommandLineOption.byLongName(stripValue(token.substring(LONG_OPTION_PREFIX.length())));
        } else if (token.startsWith(SHORT_OPTION_PREFIX) && token.length() > 1) {
            option = CommandLineOption.byShortName(stripValue(token.substring(SHORT_OPTION_PREFIX.length())));
        } else {
            throw new CommandLineException("Unexpected argument: " + token + ". Options must start with '-' or '--'.");
        }
        if (option == null) {
            throw unknownOption(token);
        }
        return option;
    }

    private static String extractValue(String token) {
        int separator = token.indexOf(VALUE_SEPARATOR);
        return separator < 0 ? null : token.substring(separator + 1);
    }

    private static String stripValue(String name) {
        int separator = name.indexOf(VALUE_SEPARATOR);
        return separator < 0 ? name : name.substring(0, separator);
    }

    private static CommandLineException unknownOption(String token) {
        return new CommandLineException("Unknown option: " + token + ". Use --help to list available options.");
    }
}
