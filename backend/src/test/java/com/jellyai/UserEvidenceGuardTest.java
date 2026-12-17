package com.jellyai;
import com.jellyai.evidence.UserEvidence;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class UserEvidenceGuardTest {
 @Test void rejectsUnboundedScansBeforeDatabaseAccess(){
  var jdbc=mock(JdbcClient.class);var evidence=new UserEvidence(jdbc,new com.jellyai.account.OwnerPolicies(jdbc));var owner=UUID.randomUUID();
  assertThrows(IllegalArgumentException.class,()->evidence.scanCommitted(owner,-1,20));
  assertThrows(IllegalArgumentException.class,()->evidence.scanCommitted(owner,0,51));
  assertThrows(IllegalArgumentException.class,()->evidence.scanCommitted(owner,0,0));
  verifyNoInteractions(jdbc);
 }
 @Test void appendRequiresApplicationTransaction(){
  var jdbc=mock(JdbcClient.class);var evidence=new UserEvidence(jdbc,new com.jellyai.account.OwnerPolicies(jdbc));
  assertThrows(IllegalStateException.class,()->evidence.appendChat(new UserEvidence.Append(UUID.randomUUID(),UUID.randomUUID(),Instant.EPOCH,1,false)));
  verifyNoInteractions(jdbc);
 }
}
