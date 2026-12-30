package com.jellyai.account;

import java.util.UUID;

public final class FixturePrivacyGate {
    public static void pending(OwnerFence fence,UUID owner){fence.arm(owner);}
    public static void clear(OwnerFence fence,UUID owner){fence.clear(owner);}
}
