package com.jm.simpleorgchart.personprofile;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.DataFormatException;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;

/** 10,000 maximum-sized photos occupy 1.83 GiB before database overhead (budget 2.5–3 GiB).
 * Input is bounded before parsing; headers and framing are checked before any raster allocation.
 * ImageIO warnings are failures, since its default recovery can accept truncated/corrupt images.
 */
@Component
public class ProfilePhotoProcessor {
    static final int MAX_INPUT = 5 * 1024 * 1024;
    private static final int MAX_OUTPUT = 192 * 1024;
    private static final byte[] PNG_SIGNATURE = {(byte)137,80,78,71,13,10,26,10};

    public ProcessedPhoto process(InputStream stream, String contentType, long contentLength) {
        if (contentLength > MAX_INPUT) throw new PhotoTooLarge();
        boolean png = "image/png".equalsIgnoreCase(contentType);
        if (!png && !"image/jpeg".equalsIgnoreCase(contentType)) throw invalid();
        try {
            byte[] input = stream.readNBytes(MAX_INPUT + 1);
            if (input.length > MAX_INPUT) throw new PhotoTooLarge();
            if (input.length == 0 || (contentLength >= 0 && contentLength != input.length)) throw invalid();
            if (png) validatePng(input); else validateJpeg(input);
            BufferedImage decoded;
            try (var imageInput = new MemoryCacheImageInputStream(new ByteArrayInputStream(input))) {
                var readers = ImageIO.getImageReadersByFormatName(png ? "png" : "jpeg");
                var reader = readers.next();
                try {
                    reader.addIIOReadWarningListener((source, warning) -> { throw invalid(); });
                    reader.setInput(imageInput, false, true);
                    dimensions(reader.getWidth(0), reader.getHeight(0));
                    if (reader.getNumImages(true) != 1) throw new InvalidPhoto("Animated photos are not supported");
                    decoded = reader.read(0);
                } finally { reader.dispose(); }
            }
            var rendered = new BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB);
            var graphics = rendered.createGraphics();
            try {
                graphics.setColor(Color.WHITE); graphics.fillRect(0, 0, 512, 512);
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                double scale = Math.min(512d / decoded.getWidth(), 512d / decoded.getHeight());
                int width = Math.max(1, (int)Math.round(decoded.getWidth() * scale));
                int height = Math.max(1, (int)Math.round(decoded.getHeight() * scale));
                graphics.drawImage(decoded, (512-width)/2, (512-height)/2, width, height, null);
            } finally { graphics.dispose(); decoded.flush(); }
            var output = new ByteArrayOutputStream();
            var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (var imageOutput = new MemoryCacheImageOutputStream(output)) {
                writer.setOutput(imageOutput);
                var parameters = writer.getDefaultWriteParam(); parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT); parameters.setCompressionQuality(0.82f);
                writer.write(null, new IIOImage(rendered, null, null), parameters);
            } finally { writer.dispose(); rendered.flush(); }
            byte[] bytes = output.toByteArray();
            if (bytes.length > MAX_OUTPUT) throw invalid();
            return new ProcessedPhoto(bytes, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        } catch (IOException | IndexOutOfBoundsException exception) {
            throw invalid(); // Never propagate decoder messages or input metadata.
        } catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("Photo digest unavailable"); }
    }

    private static void validatePng(byte[] bytes) {
        if (bytes.length < 45 || !Arrays.equals(Arrays.copyOf(bytes,8),PNG_SIGNATURE)) throw invalid();
        boolean header = false, data = false, dataEnded = false;
        long rasterBytes=0;
        var compressed=new ByteArrayOutputStream();
        for (int offset = 8; offset < bytes.length;) {
            if (bytes.length-offset < 12) throw invalid();
            int size = ByteBuffer.wrap(bytes,offset,4).getInt();
            if (size < 0 || size > bytes.length-offset-12) throw invalid();
            String type = new String(bytes,offset+4,4,StandardCharsets.US_ASCII);
            CRC32 crc = new CRC32(); crc.update(bytes,offset+4,size+4);
            if ((int)crc.getValue() != ByteBuffer.wrap(bytes,offset+8+size,4).getInt()) throw invalid();
            if (!header && !type.equals("IHDR")) throw invalid();
            if (Set.of("acTL","fcTL","fdAT").contains(type)) throw new InvalidPhoto("Animated photos are not supported");
            if (type.equals("IHDR")) {
                if (header || size != 13) throw invalid();
                int width=ByteBuffer.wrap(bytes,offset+8,4).getInt(),height=ByteBuffer.wrap(bytes,offset+12,4).getInt();
                dimensions(width,height);
                rasterBytes=pngRasterBytes(width,height,u(bytes,offset+16),u(bytes,offset+17),u(bytes,offset+20));
                if(u(bytes,offset+18)!=0 || u(bytes,offset+19)!=0) throw invalid();
                header=true;
            } else if (type.equals("IDAT")) {
                if (dataEnded) throw invalid(); data=true;
                compressed.write(bytes,offset+8,size);
            } else if (type.equals("IEND")) {
                if (!data || size != 0 || offset+12 != bytes.length) throw invalid();
                validatePngRaster(compressed.toByteArray(),rasterBytes); return;
            } else {
                if (data) dataEnded=true;
                if (!type.matches("[A-Za-z]{4}") || (Character.isUpperCase(type.charAt(0)) && !type.equals("PLTE"))) throw invalid();
            }
            offset += size+12;
        }
        throw invalid();
    }

    // ImageIO ignores bytes after the zlib end marker, even inside an otherwise valid IDAT chunk.
    // Inflate into a fixed scratch buffer and require exactly the declared scanline size and one stream.
    private static void validatePngRaster(byte[] compressed,long expectedBytes) {
        var inflater=new Inflater();
        try {
            inflater.setInput(compressed);byte[] buffer=new byte[8192];long total=0;
            while(!inflater.finished()) {
                int count=inflater.inflate(buffer);total+=count;
                if(total>expectedBytes || (count==0 && !inflater.finished())) throw invalid();
            }
            if(total!=expectedBytes || inflater.getRemaining()!=0) throw invalid();
        } catch(DataFormatException exception) { throw invalid(); }
        finally { inflater.end(); }
    }
    private static long pngRasterBytes(int width,int height,int depth,int color,int interlace) {
        int channels=switch(color) {case 0,3 -> 1;case 2 -> 3;case 4 -> 2;case 6 -> 4;default -> throw invalid();};
        if(!Set.of(1,2,4,8,16).contains(depth) || (color==3 && depth==16) || (color!=0 && color!=3 && depth<8) || interlace>1) throw invalid();
        if(interlace==0) return (((long)width*depth*channels+7)/8+1)*height;
        int[][] passes={{0,0,8,8},{4,0,8,8},{0,4,4,8},{2,0,4,4},{0,2,2,4},{1,0,2,2},{0,1,1,2}};
        long total=0;
        for(int[] pass:passes) {
            int columns=(width-pass[0]+pass[2]-1)/pass[2],rows=(height-pass[1]+pass[3]-1)/pass[3];
            if(columns>0 && rows>0) total+=(((long)columns*depth*channels+7)/8+1)*rows;
        }
        return total;
    }

    private static void validateJpeg(byte[] bytes) {
        if (bytes.length < 4 || u(bytes,0)!=255 || u(bytes,1)!=216) throw invalid();
        int offset=2; boolean frame=false, scan=false;
        while(offset<bytes.length) {
            if (u(bytes,offset++)!=255) throw invalid();
            while(offset<bytes.length && u(bytes,offset)==255) offset++;
            if(offset>=bytes.length) throw invalid();
            int marker=u(bytes,offset++);
            if(marker==217) { if(!frame || !scan || offset!=bytes.length) throw invalid(); return; }
            if(marker==216 || marker==0 || marker==1 || marker>=208 && marker<=215 || offset+2>bytes.length) throw invalid();
            int length=(u(bytes,offset)<<8)|u(bytes,offset+1);
            if(length<2 || length>bytes.length-offset) throw invalid();
            if(marker>=192 && marker<=207 && marker!=196 && marker!=200 && marker!=204) {
                if(frame) throw new InvalidPhoto("Animated photos are not supported");
                if(length<8) throw invalid();
                dimensions((u(bytes,offset+5)<<8)|u(bytes,offset+6),(u(bytes,offset+3)<<8)|u(bytes,offset+4));frame=true;
            }
            offset+=length;
            if(marker==218) {
                if(!frame) throw invalid();scan=true;
                while(offset<bytes.length) {
                    if(u(bytes,offset)!=255) {offset++;continue;}
                    int markerStart=offset++;
                    while(offset<bytes.length && u(bytes,offset)==255) offset++;
                    if(offset==bytes.length) throw invalid();
                    int next=u(bytes,offset);
                    if(next==0 || next>=208 && next<=215) {offset++;continue;}
                    offset=markerStart;break;
                }
            }
        }
        throw invalid();
    }
    private static int u(byte[] bytes,int index) { return bytes[index]&255; }
    private static void dimensions(int width,int height) {
        if(width<1 || height<1 || width>4096 || height>4096 || (long)width*height>16_000_000) throw new InvalidPhoto("Photo dimensions are not supported");
    }
    private static InvalidPhoto invalid() { return new InvalidPhoto("Photo is not a supported image"); }
    public static class PhotoTooLarge extends InvalidPhoto {
        PhotoTooLarge() { super("Photo upload exceeds the supported limit"); }
    }
    public static class InvalidPhoto extends RuntimeException {
        InvalidPhoto(String message) { super(message); }
    }
}
