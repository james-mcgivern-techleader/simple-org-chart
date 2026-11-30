package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ProfilePhotoProcessorTests {
    private final ProfilePhotoProcessor processor = new ProfilePhotoProcessor();
    @Test void rendersFreshBoundedRgbJpegForBothFormatsAndStripsMetadata() throws Exception {
        for (String format : List.of("png", "jpeg")) {
            byte[] original = fixture(format);
            byte[] annotated = format.equals("png") ? pngChunk(original, "tEXt", "Comment\0private-metadata-marker".getBytes(StandardCharsets.UTF_8)) : jpegComment(original);
            var photo = process(annotated, "image/" + format);
            var decoded = ImageIO.read(new ByteArrayInputStream(photo.bytes()));
            assertThat(decoded.getWidth()).isEqualTo(512); assertThat(decoded.getHeight()).isEqualTo(512);
            assertThat(decoded.getColorModel().hasAlpha()).isFalse();
            assertThat(photo.bytes()).hasSizeLessThanOrEqualTo(192 * 1024);
            assertThat(new String(photo.bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("private-metadata-marker");
            assertThat(photo.digest()).matches("[0-9a-f]{64}"); assertThat(photo.bytes()[0]).isEqualTo((byte) 0xff);
        }
    }
    @Test void rejectsWrongMediaTypeUnsupportedFormatsAndCorruption() throws Exception {
        reject(fixture("png"), "image/jpeg"); reject(fixture("jpeg"), "image/png");
        reject("<svg>private-marker</svg>".getBytes(), "image/svg+xml"); reject("GIF89a".getBytes(), "image/gif"); reject(new byte[50], "image/png");
        for (String format : List.of("png", "jpeg")) {
            byte[] valid = fixture(format); reject(Arrays.copyOf(valid, valid.length - 12), "image/" + format);
            byte[] trailing = Arrays.copyOf(valid, valid.length + 8); System.arraycopy("<script>".getBytes(), 0, trailing, valid.length, 8); reject(trailing, "image/" + format);
            byte[] joined = new byte[valid.length * 2]; System.arraycopy(valid,0,joined,0,valid.length);System.arraycopy(valid,0,joined,valid.length,valid.length);reject(joined,"image/"+format);
        }
        byte[] badCrc=fixture("png");badCrc[badCrc.length-1]^=1;reject(badCrc,"image/png");
    }
    @Test void rejectsDimensionsAndAnimationBeforeAttemptingRasterDecode() throws Exception {
        for(int[] dimensions:List.of(new int[]{4097,1},new int[]{1,4097},new int[]{4096,4096},new int[]{Integer.MAX_VALUE,Integer.MAX_VALUE})) {
            byte[] png=fixture("png");ByteBuffer.wrap(png).putInt(16,dimensions[0]).putInt(20,dimensions[1]);
            CRC32 crc=new CRC32();crc.update(png,12,17);ByteBuffer.wrap(png).putInt(29,(int)crc.getValue());
            assertThatThrownBy(()->process(png,"image/png")).isInstanceOf(ProfilePhotoProcessor.InvalidPhoto.class).hasMessage("Photo dimensions are not supported");
        }
        byte[] animated=pngChunk(fixture("png"),"acTL",ByteBuffer.allocate(8).putInt(2).putInt(0).array());
        assertThatThrownBy(()->process(animated,"image/png")).isInstanceOf(ProfilePhotoProcessor.InvalidPhoto.class).hasMessage("Animated photos are not supported");
        byte[] jpeg=fixture("jpeg");
        for(int i=2;i<jpeg.length-8;i++) if((jpeg[i]&255)==255&&(jpeg[i+1]&255)==192) {jpeg[i+5]=0x20;jpeg[i+6]=0;break;}
        assertThatThrownBy(()->process(jpeg,"image/jpeg")).isInstanceOf(ProfilePhotoProcessor.InvalidPhoto.class).hasMessage("Photo dimensions are not supported");
    }
    @Test void rejectsPayloadAfterPngCompressedStreamEvenInsideAValidChunk() throws Exception {
        byte[] png=fixture("png");
        var output=new ByteArrayOutputStream();output.write(png,0,8);
        for(int offset=8;offset<png.length;) {
            int size=ByteBuffer.wrap(png,offset,4).getInt();
            String type=new String(png,offset+4,4,StandardCharsets.US_ASCII);
            if(type.equals("IDAT")) {
                byte[] data=Arrays.copyOfRange(png,offset+8,offset+8+size+8);
                System.arraycopy("<script>".getBytes(StandardCharsets.US_ASCII),0,data,size,8);
                var chunk=new DataOutputStream(output);chunk.writeInt(data.length);chunk.writeBytes(type);chunk.write(data);
                var crc=new CRC32();crc.update(type.getBytes(StandardCharsets.US_ASCII));crc.update(data);chunk.writeInt((int)crc.getValue());
            } else output.write(png,offset,size+12);
            offset+=size+12;
        }
        reject(output.toByteArray(),"image/png");
    }
    @Test void enforcesClaimedAndActualByteLimitsWithoutReadingUnboundedStream() {
        InputStream forbidden=new InputStream(){public int read(){throw new AssertionError("Oversize header must be rejected before reading");}};
        assertThatThrownBy(()->processor.process(forbidden,"image/png",5L*1024*1024+1)).isInstanceOf(ProfilePhotoProcessor.InvalidPhoto.class);
        InputStream endless=new InputStream(){int count;public int read(){if(++count>5*1024*1024+1)throw new AssertionError("Unbounded read");return 0;}};
        assertThatThrownBy(()->processor.process(endless,"image/png",-1)).isInstanceOf(ProfilePhotoProcessor.InvalidPhoto.class);
    }
    private ProcessedPhoto process(byte[] bytes,String type){return processor.process(new ByteArrayInputStream(bytes),type,bytes.length);}
    private void reject(byte[] bytes,String type){assertThatThrownBy(()->process(bytes,type)).isInstanceOf(ProfilePhotoProcessor.InvalidPhoto.class);}
    static byte[] fixture(String format)throws IOException {
        var image=new BufferedImage(64,32,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<32;y++)for(int x=0;x<64;x++)image.setRGB(x,y,(x*4<<16)|(y*8<<8)|40);
        var out=new ByteArrayOutputStream();ImageIO.write(image,format,out);return out.toByteArray();
    }
    static byte[] pngChunk(byte[] png,String name,byte[] data)throws IOException {
        var out=new ByteArrayOutputStream();out.write(png,0,33);var chunk=new DataOutputStream(out);chunk.writeInt(data.length);byte[] type=name.getBytes(StandardCharsets.US_ASCII);
        chunk.write(type);chunk.write(data);var crc=new CRC32();crc.update(type);crc.update(data);chunk.writeInt((int)crc.getValue());out.write(png,33,png.length-33);return out.toByteArray();
    }
    private byte[] jpegComment(byte[] jpeg)throws IOException {
        var out=new ByteArrayOutputStream();out.write(jpeg,0,2);var chunk=new DataOutputStream(out);byte[] text="private-metadata-marker".getBytes();
        chunk.writeShort(0xfffe);chunk.writeShort(text.length+2);chunk.write(text);out.write(jpeg,2,jpeg.length-2);return out.toByteArray();
    }
}
