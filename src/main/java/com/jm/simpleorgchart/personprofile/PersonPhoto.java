package com.jm.simpleorgchart.personprofile;

import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "person_photo")
public class PersonPhoto {
    @Id @Column(name="person_id",nullable=false,updatable=false) private UUID personId;
    @Column(name="image_bytes",nullable=false,columnDefinition="bytea") private byte[] bytes;
    @Column(nullable=false,length=64) private String digest;
    protected PersonPhoto() { }
    static PersonPhoto create(UUID personId,ProcessedPhoto photo) {
        var result=new PersonPhoto();result.personId=personId;result.replace(photo);return result;
    }
    void replace(ProcessedPhoto photo) { bytes=photo.bytes();digest=photo.digest(); }
    public byte[] getBytes() { return bytes.clone(); }
    public String getDigest() { return digest; }
}
