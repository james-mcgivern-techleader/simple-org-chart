package com.jm.simpleorgchart.personprofile;

/** Only a freshly rendered JPEG crosses the persistence boundary. */
public record ProcessedPhoto(byte[] bytes, String digest) {
    public ProcessedPhoto { bytes = bytes.clone(); }
    @Override public byte[] bytes() { return bytes.clone(); }
}
