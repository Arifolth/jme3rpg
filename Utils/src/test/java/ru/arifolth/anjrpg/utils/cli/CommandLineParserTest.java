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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandLineParserTest {
    private final CommandLineParser parser = new CommandLineParser();

    @Test
    @DisplayName("command line: long options with separate values")
    void parsesLongOptions() {
        ConversionSettings settings = parser.parse("--input", "model.glb", "--output", "result.j3o");

        assertEquals(absolute("model.glb"), settings.getInput());
        assertEquals(absolute("result.j3o"), settings.getOutput());
    }

    @Test
    @DisplayName("command line: short options")
    void parsesShortOptions() {
        ConversionSettings settings = parser.parse("-i", "model.glb", "-o", "result.j3o", "-f", "-v");

        assertEquals(absolute("model.glb"), settings.getInput());
        assertEquals(absolute("result.j3o"), settings.getOutput());
        assertTrue(settings.isForce());
        assertTrue(settings.isVerbose());
    }

    @Test
    @DisplayName("command line: --option=value and -o=value syntax")
    void parsesInlineValues() {
        ConversionSettings settings = parser.parse("--input=model.glb", "-o=result.j3o");

        assertEquals(absolute("model.glb"), settings.getInput());
        assertEquals(absolute("result.j3o"), settings.getOutput());
    }

    @Test
    @DisplayName("command line: output defaults to the input name with a .j3o extension")
    void derivesOutputFromInput() {
        ConversionSettings settings = parser.parse("--input", "model.glb");

        assertEquals(absolute("model.j3o"), settings.getOutput());
    }

    @Test
    @DisplayName("command line: flags do not require a value")
    void parsesFlags() {
        ConversionSettings settings = parser.parse("--input", "model.glb", "--force", "--verbose");

        assertTrue(settings.isForce());
        assertTrue(settings.isVerbose());
    }

    @Test
    @DisplayName("command line: --help short-circuits validation")
    void helpSkipsValidation() {
        ConversionSettings settings = parser.parse("--help", "--input");

        assertTrue(settings.isHelpRequested());
        assertNull(settings.getInput());
    }

    @Test
    @DisplayName("command line: missing --input is rejected")
    void rejectsMissingInput() {
        CommandLineException e = assertThrows(CommandLineException.class, parser::parse);

        assertTrue(e.getMessage().contains("--input"));
    }

    @Test
    @DisplayName("command line: unknown option is rejected")
    void rejectsUnknownOption() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--unknown", "value"));

        assertTrue(e.getMessage().contains("Unknown option"));
    }

    @Test
    @DisplayName("command line: missing option value is rejected")
    void rejectsMissingValue() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--input"));

        assertTrue(e.getMessage().contains("Missing value"));
    }

    @Test
    @DisplayName("command line: duplicate option is rejected")
    void rejectsDuplicateOption() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--input", "model.glb", "--input", "other.glb"));

        assertTrue(e.getMessage().contains("only once"));
    }

    @Test
    @DisplayName("command line: output without the .j3o extension is rejected")
    void rejectsOutputWithoutJ3oExtension() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--input", "model.glb", "--output", "model.zip"));

        assertTrue(e.getMessage().contains(".j3o"));
    }

    @Test
    @DisplayName("command line: identical input and output are rejected")
    void rejectsSameInputAndOutput() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--input", "model.j3o", "--output", "model.j3o"));

        assertTrue(e.getMessage().contains("different files"));
    }

    @Test
    @DisplayName("command line: positional arguments are rejected")
    void rejectsUnexpectedArgument() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("model.glb"));

        assertTrue(e.getMessage().contains("Unexpected argument"));
    }

    @Test
    @DisplayName("command line: a value passed to a flag is rejected")
    void rejectsValueForFlag() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--force=true"));

        assertTrue(e.getMessage().contains("does not take a value"));
    }

    @Test
    @DisplayName("command line: an empty option value is rejected")
    void rejectsEmptyValue() {
        CommandLineException e = assertThrows(CommandLineException.class,
                () -> parser.parse("--input="));

        assertTrue(e.getMessage().contains("Empty value"));
    }

    @Test
    @DisplayName("command line: help lists every option")
    void usageListsEveryOption() {
        String usage = CommandLineOption.usage();

        for (CommandLineOption option : CommandLineOption.values()) {
            assertTrue(usage.contains("--" + option.getLongName()));
            assertTrue(usage.contains("-" + option.getShortName()));
        }
    }

    private static Path absolute(String path) {
        return Path.of(path).toAbsolutePath().normalize();
    }
}
