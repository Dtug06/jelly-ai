package com.jellyai.conversation;

import java.util.*;
import java.util.function.Consumer;

/** Finite transport simulation. No sockets, address lookups or arbitrary URLs. */
public final class FixtureReader {
    static final String URL="https://news.example.test/";
    public enum Answer { PUBLIC4, PUBLIC6, NONPUBLIC, UNKNOWN }
    public record Hop(List<Answer> answers,Answer peer,boolean tls,String redirect,
                      long wire,long decoded,String text,boolean accessible){}
    private FixtureReader(){}

    public static String read(List<Hop> script,Consumer<Map<String,Object>> capture){
        long wire=0,decoded=0;
        for(int index=0;index<script.size()&&index<=3;index++){
            var hop=script.get(index);
            if(hop.answers().isEmpty()||hop.answers().stream().anyMatch(a->a!=Answer.PUBLIC4&&a!=Answer.PUBLIC6))
                throw new IllegalArgumentException();
            var pinned=hop.answers().getFirst();
            if(hop.peer()!=pinned||!hop.tls())throw new IllegalArgumentException();
            capture.accept(Map.of("method","GET","url",URL));
            if(hop.wire()<0||hop.decoded()<0||hop.wire()>1_000_000-wire||hop.decoded()>1_000_000-decoded
                    ||!hop.accessible())throw new IllegalArgumentException();
            wire+=hop.wire();
            decoded+=hop.decoded();
            if(hop.redirect()!=null){
                if(!URL.equals(hop.redirect()))throw new IllegalArgumentException();
                continue;
            }
            var text=hop.text();
            if(text==null||text.isBlank()||text.codePointCount(0,text.length())>8000
                    ||text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>hop.decoded())
                throw new IllegalArgumentException();
            return text;
        }
        throw new IllegalArgumentException();
    }
}
