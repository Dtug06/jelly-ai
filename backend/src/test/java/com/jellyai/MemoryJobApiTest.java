package com.jellyai;
import com.jellyai.memory.MemoryJobs;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;
@SpringJUnitConfig(MemoryJobApiTest.Config.class) @WebAppConfiguration @ActiveProfiles("local")
class MemoryJobApiTest {
 @Configuration @EnableWebMvc @EnableWebSecurity @Import({SecurityConfiguration.class,MemoryJobApi.class,ApiErrors.class})
 static class Config {@Bean MemoryJobs jobs(){return mock(MemoryJobs.class);}}
 @Autowired WebApplicationContext context;@Autowired MemoryJobs jobs;MockMvc mvc;
 final UUID owner=UUID.randomUUID(),id=UUID.randomUUID();
 @BeforeEach void setup(){reset(jobs);mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();}
 org.springframework.security.core.Authentication principal(){return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(owner,null,List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_OWNER")));}
 @Test void requiresAuthenticationBeforeParsing()throws Exception{
  for(String path:List.of("/api/v1/memory-jobs/not-a-uuid","/api/v1/memory-jobs?state=bad"))mvc.perform(get(path)).andExpect(status().isUnauthorized());verifyNoInteractions(jobs);
 }
 @Test void projectsOnlyOwnerMetadataAndDeniesMutation()throws Exception{
  when(jobs.get(owner,id)).thenReturn(new MemoryJobs.View(id,"COMPLETED","PROCESSED",null,List.of(UUID.randomUUID())));
  mvc.perform(get("/api/v1/memory-jobs/"+id).with(authentication(principal()))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.blockIds.length()").value(1)).andExpect(jsonPath("$.text").doesNotExist());
  when(jobs.get(owner,id)).thenThrow(new com.jellyai.conversation.ConversationFault(404,"NOT_FOUND"));mvc.perform(get("/api/v1/memory-jobs/"+id).with(authentication(principal()))).andExpect(status().isNotFound());
  mvc.perform(get("/api/v1/memory-jobs/not-a-uuid").with(authentication(principal()))).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/memory-jobs").with(authentication(principal()))).andExpect(status().isForbidden());
 }
}
