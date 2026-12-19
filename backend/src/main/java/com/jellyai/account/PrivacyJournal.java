package com.jellyai.account;

import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.io.IOException;
import com.jellyai.context.RecallCatalog;
import static java.nio.file.StandardOpenOption.*;

/** Single writer, separate append-only witness outside the restore set. Never bootstrap on recovery. */
final class PrivacyJournal {
    private final Path log, witness;
    private String last;
    PrivacyJournal(Path log,Path witness) {
        this.log=log.toAbsolutePath().normalize();
        this.witness=witness.toAbsolutePath().normalize();
        if(this.log.equals(this.witness))throw new IllegalArgumentException();
    }

    private static void force(Path file,String line,boolean create) {
        try(var ch=FileChannel.open(file,WRITE,create?CREATE_NEW:APPEND,LinkOption.NOFOLLOW_LINKS)){
            ByteBuffer b=StandardCharsets.UTF_8.encode(line+"\n");
            while(b.hasRemaining())ch.write(b);
            ch.force(true);
        }catch(IOException e){throw new IllegalStateException("STORE_UNAVAILABLE",e);}
    }

    void initialize(UUID id) {
        String header="v1/"+id;
        force(log,header,true);
        last=RecallCatalog.digest(header);
        force(witness,last,true);
    }

    private static List<String> lines(Path file) throws IOException {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException();
        String value=Files.readString(file);
        if(!value.endsWith("\n"))throw new IOException();
        return Arrays.asList(value.substring(0,value.length()-1).split("\n",-1));
    }

    synchronized List<String> verify(UUID id){
        try {
            var entries=lines(log);
            var heads=lines(witness);
            if(entries.size()!=heads.size()||!entries.getFirst().equals("v1/"+id))throw new IOException();
            String hash="";
            for(int i=0;i<entries.size();i++){
                hash=RecallCatalog.digest(hash+entries.get(i));
                if(!hash.equals(heads.get(i)))throw new IOException();
            }
            if(last!=null&&!heads.contains(last))throw new IOException();
            last=hash;
            return List.copyOf(entries.subList(1,entries.size()));
        }catch(IOException e){throw new IllegalStateException("FRESHNESS_UNVERIFIED",e);}
    }

    synchronized void current(UUID id){
        String expected=last;
        verify(id);
        if(!Objects.equals(expected,last))throw new IllegalStateException("UNRECONCILED_HEAD");
    }

    synchronized void append(UUID id,String line){
        String expected=last;
        verify(id);
        if(!last.equals(expected)||line.contains("\n"))throw new IllegalStateException("STALE_STORE");
        force(log,line,false);
        last=RecallCatalog.digest(last+line);
        force(witness,last,false);
        verify(id);
    }
}
