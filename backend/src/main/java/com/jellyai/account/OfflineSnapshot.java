package com.jellyai.account;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Offline operator only. No Spring registration, key lookup, network or plaintext staging. */
public final class OfflineSnapshot {
    private OfflineSnapshot(){}
    public record Header(UUID snapshot,UUID store,long sequence,String head,Instant captured,int keyVersion) {
        public Header {
            Objects.requireNonNull(snapshot);Objects.requireNonNull(store);Objects.requireNonNull(captured);
            if(sequence<0 || !head.matches("[a-f0-9]{64}") || keyVersion<1)throw new IllegalArgumentException();
        }
        byte[] aad(){
            return ("Jelly-S4/PG17.7/V29/1/"+snapshot+"/"+store+"/"+sequence+"/"+head+"/"+captured+"/"+keyVersion)
                .getBytes(StandardCharsets.UTF_8);
        }
        public Instant expires(){return captured.plus(Duration.ofDays(7));}
    }
    public enum Health { VERIFIED, MISSED_VERIFICATION, RPO_BREACH, EXPIRED }
    public static Health health(Header header,Instant now){
        Duration age=Duration.between(header.captured,now);
        if(age.isNegative())throw new IllegalStateException("CLOCK_UNVERIFIED");
        if(!now.isBefore(header.expires()))return Health.EXPIRED;
        if(age.compareTo(Duration.ofHours(24))>0)return Health.RPO_BREACH;
        return age.compareTo(Duration.ofHours(12))>=0?Health.MISSED_VERIFICATION:Health.VERIFIED;
    }
    private static final SecureRandom RANDOM=new SecureRandom();
    private static byte[] crypt(int mode,SecretKey key,byte[] iv,Header header,byte[] data)
            throws GeneralSecurityException {
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,key,new GCMParameterSpec(128,iv));
        cipher.updateAAD(header.aad());
        return cipher.doFinal(data);
    }
    public static byte[] seal(Header header,SecretKey custody,byte[] dump) throws GeneralSecurityException {
        byte[] raw=new byte[32],wrapNonce=new byte[12],nonce=new byte[12];
        RANDOM.nextBytes(raw);RANDOM.nextBytes(wrapNonce);RANDOM.nextBytes(nonce);
        try {
            byte[] wrapped=crypt(Cipher.ENCRYPT_MODE,custody,wrapNonce,header,raw);
            byte[] body=crypt(Cipher.ENCRYPT_MODE,new SecretKeySpec(raw,"AES"),nonce,header,dump);
            byte[] aad=header.aad();
            return ByteBuffer.allocate(4+aad.length+72+body.length).putInt(aad.length).put(aad)
                .put(wrapNonce).put(wrapped).put(nonce).put(body).array();
        } finally { Arrays.fill(raw,(byte)0); }
    }
    public static byte[] open(Header expected,SecretKey custody,byte[] archive,Instant now)
            throws GeneralSecurityException {
        if(health(expected,now)==Health.EXPIRED || archive.length<92)throw new GeneralSecurityException("QUARANTINE");
        var buf=ByteBuffer.wrap(archive);
        byte[] aad=expected.aad();
        if(buf.getInt()!=aad.length || buf.remaining()<aad.length+88)throw new GeneralSecurityException("HEADER");
        byte[] actual=new byte[aad.length],wrapNonce=new byte[12],wrapped=new byte[48],nonce=new byte[12];
        buf.get(actual).get(wrapNonce).get(wrapped).get(nonce);
        if(!MessageDigest.isEqual(aad,actual))throw new GeneralSecurityException("IDENTITY");
        byte[] raw=crypt(Cipher.DECRYPT_MODE,custody,wrapNonce,expected,wrapped);
        try {
            byte[] body=new byte[buf.remaining()];
            buf.get(body);
            return crypt(Cipher.DECRYPT_MODE,new SecretKeySpec(raw,"AES"),nonce,expected,body);
        } finally { Arrays.fill(raw,(byte)0); }
    }
}
