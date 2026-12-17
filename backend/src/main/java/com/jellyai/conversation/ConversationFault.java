package com.jellyai.conversation;
public class ConversationFault extends RuntimeException {
 private final int status;
 private final String code;
 public ConversationFault(int status,String code){super(code);this.status=status;this.code=code;}
 public int status(){return status;}
 public String code(){return code;}
}
