package demo;

import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Draws into a picture in memory and writes and reads it.
 */
final class Pictures {
    static String run() throws IOException {
        BufferedImage picture = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = picture.createGraphics();

        graphics.setComposite(AlphaComposite.Src);
        graphics.setColor(new Color(255, 0, 0, 128));
        graphics.fillRect(0, 0, 4, 4);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setStroke(new BasicStroke(2));
        graphics.draw(new Ellipse2D.Double(5, 5, 2, 2));
        graphics.dispose();

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        ImageIO.write(picture, "png", output);

        BufferedImage read = ImageIO.read(new ByteArrayInputStream(output.toByteArray()));
        ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();

        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            reader.setInput(input);
            reader.read(0);
        } finally {
            reader.dispose();
        }

        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam parameters = writer.getDefaultWriteParam();

        parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);

        try (MemoryCacheImageOutputStream jpeg = new MemoryCacheImageOutputStream(new ByteArrayOutputStream())) {
            writer.setOutput(jpeg);
            writer.write(null, new IIOImage(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), null, null), parameters);
        } finally {
            writer.dispose();
        }

        return read.getWidth() + " " + Integer.toHexString(((DataBufferInt) picture.getRaster().getDataBuffer()).getData()[0]);
    }

    private Pictures() {
    }
}
