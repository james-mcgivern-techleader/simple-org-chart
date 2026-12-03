package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;

@SpringBootTest
@ConfiguredApplicationTest
class OrganisationHistoryBlobStoreTests extends PostgresIntegrationTest {
    @Autowired OrganisationHistoryBlobStore blobs;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    static String digest(byte[] bytes) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); } catch(Exception e) { throw new AssertionError(e); } }
    @Test void verifiesDeduplicatesAndCopiesRetainedBytes() {
        byte[] bytes={1,2,3};String digest=digest(bytes);blobs.put(digest,bytes);blobs.put(digest,bytes);
        bytes[0]=9;assertThat(blobs.require(digest)).containsExactly(1,2,3);
        var loaded=blobs.require(digest);loaded[0]=8;assertThat(blobs.require(digest)).containsExactly(1,2,3);
        assertThat(jdbc.queryForObject("select count(*) from organisation_history_blob",Long.class)).isEqualTo(1);
    }
    @Test void rejectsInvalidDigestSizeAndMissingContent() {
        assertThatThrownBy(()->blobs.put("a".repeat(64),new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->blobs.put(digest(new byte[0]),new byte[0])).isInstanceOf(IllegalArgumentException.class);
        byte[] large=new byte[192*1024+1];assertThatThrownBy(()->blobs.put(digest(large),large)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->blobs.require("a".repeat(64))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->blobs.require("bad")).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void participatesInTheOrganisationTransaction() {
        byte[] bytes={4,5,6};String digest=digest(bytes);
        assertThatThrownBy(()->new TransactionTemplate(transactions).executeWithoutResult(status->{blobs.put(digest,bytes);throw new IllegalStateException("abort");})).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->blobs.require(digest)).isInstanceOf(IllegalStateException.class);
    }
}
