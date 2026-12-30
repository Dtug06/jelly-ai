package com.jellyai.conversation;

import com.jellyai.context.SyntheticContext.Envelope;
import java.time.ZoneId;
import java.util.ArrayList;

/** Real local result registration for accounting tests with synthetic model calls. */
public final class TimeRounds {
    private final ArrayList<SyntheticTools.Outcome> results=new ArrayList<>();
    public Envelope next(AttemptLifecycle life,AttemptLifecycle.Dispatch work,AttemptLifecycle.CallProof proof){
        int n=results.size()+1;
        var call=new OfflineLoop.TimeCall("time"+n,ZoneId.of("Asia/Ho_Chi_Minh"));
        if(n==2)call=new OfflineLoop.TimeCall("time2",ZoneId.of("UTC"));
        if(n==3)call=new OfflineLoop.TimeCall("time3",ZoneId.of("Asia/Tokyo"));
        results.add(life.localTime(work,proof,call,n,life::toolNow));
        return life.rebuild(work,proof,java.util.List.of(call),results);
    }
}
