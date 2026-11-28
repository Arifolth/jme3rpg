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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * The validated result of parsing the model converter command line.
 *
 * <p>Instances are created by {@link CommandLineParser} and filled in by the
 * {@link CommandLineOption} constants. All paths are absolute and normalized.</p>
 */
public final class ConversionSettings {
    static final String J3O_EXTENSION = ".j3o";

    private Path input;
    private Path output;
    private boolean force;
    private boolean verbose;
    private boolean helpRequested;

    ConversionSettings() {
    }

    public Path getInput() {
        return input;
    }

    public Path getOutput() {
        return output;
    }

    public boolean isForce() {
        return force;
    }

    public boolean isVerbose() {
        return verbose;
    }

    public boolean isHelpRequested() {
        return helpRequested;
    }

    void setInput(Path input) {
        this.input = input;
    }

    void setOutput(Path output) {
        this.output = output;
    }

    void setForce(boolean force) {
        this.force = force;
    }

    void setVerbose(boolean verbose) {
        this.verbose = verbose;
    }

    void setHelpRequested(boolean helpRequested) {
        this.helpRequested = helpRequested;
    }

    /**
     * Validates the combination of options and fills in the default output
     * path when it was not supplied explicitly.
     *
     * @throws CommandLineException if a required option is missing or an
     *                              option value conflicts with another one
     */
    void validate() {
        if (input == null) {
            throw new CommandLineException("Missing required option: --input.");
        }
        if (input.getFileName() == null) {
            throw new CommandLineException("Input path has no file name: " + input);
        }
        if (output == null) {
            output = defaultOutput(input);
        }
        if (!hasJ3oExtension(output)) {
            throw new CommandLineException("Output file must have the " + J3O_EXTENSION + " extension: " + output);
        }
        if (Files.isDirectory(output)) {
            throw new CommandLineException("Output path is a directory: " + output);
        }
        if (input.equals(output)) {
            throw new CommandLineException("Input and output must be different files: " + input);
        }
    }

    private static Path defaultOutput(Path input) {
        String fileName = String.valueOf(input.getFileName());
        int dot = fileName.lastIndexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        return input.resolveSibling(baseName + J3O_EXTENSION);
    }

    private static boolean hasJ3oExtension(Path output) {
        Path fileName = output.getFileName();
        return fileName != null
                && fileName.toString().toLowerCase(Locale.ROOT).endsWith(J3O_EXTENSION);
    }
}
