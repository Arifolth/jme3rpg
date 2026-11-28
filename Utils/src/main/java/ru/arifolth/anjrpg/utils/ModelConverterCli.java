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

package ru.arifolth.anjrpg.utils;

import ru.arifolth.anjrpg.utils.cli.CommandLineException;
import ru.arifolth.anjrpg.utils.cli.CommandLineOption;
import ru.arifolth.anjrpg.utils.cli.CommandLineParser;
import ru.arifolth.anjrpg.utils.cli.ConversionSettings;
import ru.arifolth.anjrpg.utils.convert.ModelConverter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Command line entry point of the model converter.
 *
 * <p>Usage: {@code java -jar Utils.jar --input model.glb [--output model.j3o]}.
 * Run with {@code --help} for the full option list.</p>
 */
public final class ModelConverterCli {
    private static final Logger LOGGER = Logger.getLogger(ModelConverterCli.class.getName());
    private static final int EXIT_FAILURE = 1;
    private static final int EXIT_USAGE = 2;

    private ModelConverterCli() {
    }

    public static void main(String[] args) {
        ConversionSettings settings;
        try {
            settings = new CommandLineParser().parse(args);
        } catch (CommandLineException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println();
            System.err.print(CommandLineOption.usage());
            System.exit(EXIT_USAGE);
            return;
        }

        if (settings.isHelpRequested()) {
            System.out.print(CommandLineOption.usage());
            return;
        }

        configureLogging(settings.isVerbose());

        try {
            Path output = new ModelConverter().convert(
                    settings.getInput(), settings.getOutput(), settings.isForce());
            System.out.println("Converted " + settings.getInput() + " -> " + output);
        } catch (IOException e) {
            System.err.println("Conversion failed: " + e.getMessage());
            System.exit(EXIT_FAILURE);
        } catch (RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Conversion failed", e);
            System.exit(EXIT_FAILURE);
        }
    }

    private static void configureLogging(boolean verbose) {
        Level applicationLevel = verbose ? Level.ALL : Level.INFO;
        Level jmeLevel = verbose ? Level.ALL : Level.SEVERE;

        Logger rootLogger = Logger.getLogger("");
        rootLogger.setLevel(applicationLevel);
        for (Handler handler : rootLogger.getHandlers()) {
            handler.setLevel(applicationLevel);
        }
        Logger.getLogger("com.jme3").setLevel(jmeLevel);
    }
}
