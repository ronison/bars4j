/* ================================================================
 * Bars4J : Java Barcode Library
 * ================================================================
 *
 * Project Info:  https://github.com/ronison/bars4j
 * Project Lead:  Flavio Sampaio (contato@ronison.com.br);
 *
 * (C) Copyright 2005, by Favio Sampaio
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.bars4j.demo;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bars4j.api.BarcodeGenerator;
import org.bars4j.format.BarcodeRegistry;
import org.bars4j.render.RenderSpec;
import org.bars4j.util.ImageUtil;

/**
 * Demonstrates the new unified API, including the self-contained QRCode implementation.
 *
 * <p>Run with: {@code mvn exec:java -Dexec.mainClass=org.bars4j.demo.QRCodeDemo}
 */
public class QRCodeDemo {

    private static final Logger LOG = Logger.getLogger(QRCodeDemo.class.getName());

    public static void main(String[] args) {
        new File("./images").mkdirs();

        try {
            System.out.println("Registered formats: " + BarcodeRegistry.getInstance().ids());

            // A QRCode rendered with the default settings (ecc level M, module size 4).
            String text = "https://github.com/ronison/bars4j";
            BufferedImage image = BarcodeGenerator.of("QRCODE").toImage(text);
            saveToPNG(image, "QRCode.png");
            saveToSVG(BarcodeGenerator.of("QRCODE").toSvg(text), "QRCode.svg");
            System.out.println("QRCODE: " + image.getWidth() + "x" + image.getHeight() + "px -> images/QRCode.png");

            // A larger QRCode: bigger modules and a margin-friendly rendering.
            RenderSpec big = new RenderSpec(1, 70, 2.0, 8, Color.BLACK, Color.WHITE);
            saveToPNG(BarcodeGenerator.of("QRCODE").with(big).toImage("Bars4J QRCode demo"), "QRCode-big.png");

            // The same unified entry point works for the 1D formats too.
            String eanSvg = BarcodeGenerator.of("EAN13").toSvg("789100031550");
            saveToSVG(eanSvg, "EAN13-from-new-api.svg");
            System.out.println("EAN13 via unified API -> images/EAN13-from-new-api.svg");

            // Data Matrix (ECC200), rendered with the same unified API.
            String dmText = "https://github.com/ronison/bars4j";
            BufferedImage dmImage = BarcodeGenerator.of("DATAMATRIX").toImage(dmText);
            saveToPNG(dmImage, "DataMatrix.png");
            saveToSVG(BarcodeGenerator.of("DATAMATRIX").toSvg(dmText), "DataMatrix.svg");
            System.out.println("DATAMATRIX: " + dmImage.getWidth() + "x" + dmImage.getHeight() + "px -> images/DataMatrix.png");

            // PDF417 (ISO/IEC 15438), rendered with the same unified API.
            String pdfText = "https://github.com/ronison/bars4j";
            BufferedImage pdfImage = BarcodeGenerator.of("PDF417").toImage(pdfText);
            saveToPNG(pdfImage, "PDF417.png");
            saveToSVG(BarcodeGenerator.of("PDF417").toSvg(pdfText), "PDF417.svg");
            System.out.println("PDF417: " + pdfImage.getWidth() + "x" + pdfImage.getHeight() + "px -> images/PDF417.png");

            // Aztec (ISO/IEC 24778), rendered with the same unified API.
            String azText = "https://github.com/ronison/bars4j";
            BufferedImage azImage = BarcodeGenerator.of("AZTEC").toImage(azText);
            saveToPNG(azImage, "Aztec.png");
            saveToSVG(BarcodeGenerator.of("AZTEC").toSvg(azText), "Aztec.svg");
            System.out.println("AZTEC: " + azImage.getWidth() + "x" + azImage.getHeight() + "px -> images/Aztec.png");
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Failed to generate demo barcodes", e);
        }
    }

    static void saveToPNG(BufferedImage img, String fileName) {
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream("./images/" + fileName)) {
            ImageUtil.encodeAndWrite(img, ImageUtil.PNG, fos, 96, 96);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Failed to save PNG: " + fileName, e);
        }
    }

    static void saveToSVG(String data, String fileName) {
        try (PrintWriter writer = new PrintWriter("./images/" + fileName, "UTF-8")) {
            writer.append(data);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Failed to save SVG: " + fileName, e);
        }
    }
}
