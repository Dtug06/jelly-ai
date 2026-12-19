package com.jellyai;

import com.jellyai.account.OwnerPolicies;
import com.jellyai.conversation.ConversationFault;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
record MemorySettingsApi(OwnerPolicies policies,com.jellyai.account.OwnerFence fence) {
    @GetMapping("/api/v1/settings/memory")
    ResponseEntity<OwnerPolicies.Flags> flags(Authentication authentication) {
        var owner = (UUID) authentication.getPrincipal();
        return fence.withOwner(owner,()->{
            var flags=policies.flags(owner).orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(flags);
        });
    }
}
