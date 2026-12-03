package com.jm.simpleorgchart.history;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Internal retained-photo boundary; no ordinary profile endpoint exposes these bytes. */
@Component
@Transactional(readOnly = true)
public class OrganisationHistoryBlobStore {
    private final OrganisationHistoryStore store;
    public OrganisationHistoryBlobStore(OrganisationHistoryStore store) { this.store=store; }
    @Transactional public void put(String digest,byte[] bytes) { validate(digest,bytes);store.putBlob(digest,bytes); }
    public byte[] require(String digest) {
        long started=System.nanoTime();
        try {
        requireDigest(digest);
        byte[] bytes=store.findBlob(digest).orElseThrow(()->new IllegalStateException("Required historical photo is unavailable"));
        validate(digest,bytes);return bytes.clone();
        } catch(RuntimeException failure) {
            OrganisationHistoryDiagnostics.log("blob","UNAVAILABLE",-1,0,started);
            throw failure;
        }
    }
    public static void validate(String digest,byte[] bytes) {
        requireDigest(digest);Objects.requireNonNull(bytes,"Photo bytes are required");
        if(bytes.length<1 || bytes.length>OrganisationHistoryStore.MAX_BLOB_BYTES)throw new IllegalArgumentException("Invalid historical photo size");
        try {if(!digest.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))))throw new IllegalArgumentException("Historical photo digest does not match content");}
        catch(NoSuchAlgorithmException exception) {throw new IllegalStateException("SHA-256 unavailable",exception);}
    }
    private static void requireDigest(String digest) {if(digest==null || !digest.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid historical photo digest");}
}
