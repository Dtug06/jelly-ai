package com.jellyai;
import com.jellyai.memory.MemoryJobs;
import org.springframework.web.bind.annotation.*;
@RestController
class MemoryJobApi {
 private final MemoryJobs jobs;
 MemoryJobApi(MemoryJobs jobs){this.jobs=jobs;}
 @GetMapping("/api/v1/memory-jobs/{id}")
 org.springframework.http.ResponseEntity<MemoryJobs.View> get(org.springframework.security.core.Authentication auth,@PathVariable String id){return org.springframework.http.ResponseEntity.ok().header("Cache-Control","no-store").body(jobs.get((java.util.UUID)auth.getPrincipal(),ConversationApi.uuid(id)));}
 @GetMapping("/api/v1/memory-jobs")
 org.springframework.http.ResponseEntity<java.util.List<MemoryJobs.View>> list(org.springframework.security.core.Authentication auth,@RequestParam(required=false) String state){return org.springframework.http.ResponseEntity.ok().header("Cache-Control","no-store").body(jobs.list((java.util.UUID)auth.getPrincipal(),state));}
}
