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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Every command line option supported by the model converter.
 *
 * <p>An option owns the logic that turns its raw string value into a typed
 * entry of the {@link ConversionSettings}. The parser stays generic: it only
 * tokenizes the arguments, resolves the option and delegates the value to
 * {@link #process(ConversionSettings, String)}.</p>
 */
public enum CommandLineOption {
    INPUT("input", "i", true, "Source model file (glb, gltf, obj, fbx or j3o).") {
        @Override
        void process(ConversionSettings settings, String value) {
            settings.setInput(path(value, "input"));
        }
    },
    OUTPUT("output", "o", true, "Destination .j3o file. Defaults to <input name>.j3o.") {
        @Override
        void process(ConversionSettings settings, String value) {
            settings.setOutput(path(value, "output"));
        }
    },
    FORCE("force", "f", false, "Overwrite the output file if it already exists.") {
        @Override
        void process(ConversionSettings settings, String value) {
            settings.setForce(true);
        }
    },
    VERBOSE("verbose", "v", false, "Enable detailed logging.") {
        @Override
        void process(ConversionSettings settings, String value) {
            settings.setVerbose(true);
        }
    },
    HELP("help", "h", false, "Show this help and exit.") {
        @Override
        void process(ConversionSettings settings, String value) {
            settings.setHelpRequested(true);
        }
    };

    private final String longName;
    private final String shortName;
    private final boolean valueRequired;
    private final String description;

    CommandLineOption(String longName, String shortName, boolean valueRequired, String description) {
        this.longName = longName;
        this.shortName = shortName;
        this.valueRequired = valueRequired;
        this.description = description;
    }

    public String getLongName() {
        return longName;
    }

    public String getShortName() {
        return shortName;
    }

    public boolean isValueRequired() {
        return valueRequired;
    }

    public String getDescription() {
        return description;
    }

    /**
     * Applies this option to the settings being built.
     *
     * @param settings the settings under construction
     * @param value    the raw value, or {@code null} for options that take no value
     */
    abstract void process(ConversionSettings settings, String value);

    static CommandLineOption byLongName(String name) {
        for (CommandLineOption option : values()) {
            if (option.longName.equals(name)) {
                return option;
            }
        }
        return null;
    }

    static CommandLineOption byShortName(String name) {
        for (CommandLineOption option : values()) {
            if (option.shortName.equals(name)) {
                return option;
            }
        }
        return null;
    }

    private static Path path(String value, String optionName) {
        try {
            return Path.of(value).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            throw new CommandLineException("Invalid path for --" + optionName + ": " + value);
        }
    }

    /**
     * Builds the complete help screen from the option metadata.
     *
     * @return the usage text, terminated with a line separator
     */
    public static String usage() {
        StringBuilder usage = new StringBuilder()
                .append("Usage: java -jar Utils.jar [options]")
                .append(System.lineSeparator())
                .append(System.lineSeparator())
                .append("ANJRpg Utils (bundled with ANJRpg; no separate version)\n" +
                        "Copyright (C) 2014-2026 Alexander Nilov\n" +
                        "License GPLv3+: GNU GPL version 3 or later <https://gnu.org/licenses/gpl.html>\n" +
                        "This is free software: you are free to change and redistribute it.\n" +
                        "There is NO WARRANTY, to the extent permitted by law.")
                .append(System.lineSeparator())
                .append(System.lineSeparator())
                .append("Converts an external model into a jMonkeyEngine .j3o file.")
                .append(System.lineSeparator())
                .append("Supported source formats: glb, gltf, obj, fbx, j3o.")
                .append(System.lineSeparator())
                .append(System.lineSeparator())
                .append("Options:")
                .append(System.lineSeparator());

        for (CommandLineOption option : values()) {
            String flag = "-" + option.shortName + ", --" + option.longName
                    + (option.valueRequired ? " <file>" : "");
            usage.append(String.format("  %-24s %s", flag, option.description))
                    .append(System.lineSeparator());
        }

        return usage.append(System.lineSeparator())
                .append("Examples:")
                .append(System.lineSeparator())
                .append("  java -jar Utils.jar --input knight.glb")
                .append(System.lineSeparator())
                .append("  java -jar Utils.jar -i knight.glb -o assets/Models/knight.j3o --force")
                .append(System.lineSeparator())
                .toString();
    }
}
