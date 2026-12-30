package com.jellyai.conversation;

import com.jellyai.context.RecallCatalog;
import com.jellyai.context.SyntheticContext.Envelope;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import tools.jackson.databind.json.JsonMapper;

/** One synthetic attempt. Only typed tool results travel into later requests. */
final class OfflineLoop {
    private static final JsonMapper JSON=new JsonMapper();
    interface Plan {String id();}
    record TimeCall(String id,ZoneId zone) implements Plan {}
    record TimeResult(String utc,String local,String weekday,String timezone){}
    private final Set<String> ids=new HashSet<>();
    private final Set<ZoneId> zones=new HashSet<>();
    private final List<Object> results=new ArrayList<>();
    private final Set<String> projections=new HashSet<>();
    private final java.util.function.Consumer<Map<String,Object>> capture;
    private final AttemptLifecycle life;
    private final AttemptLifecycle.Dispatch work;
    private final ModelGateway gateway;
    private final BooleanSupplier cancelled;
    private final long started;
    private final java.util.function.Supplier<Instant> timeSource;

    OfflineLoop(AttemptLifecycle life,AttemptLifecycle.Dispatch work,ModelGateway gateway,
                BooleanSupplier cancelled,long started,java.util.function.Supplier<Instant> timeSource,
                java.util.function.Consumer<Map<String,Object>> capture){
        this.capture=capture;
        this.timeSource=timeSource;
        this.life=life;this.work=work;this.gateway=gateway;this.cancelled=cancelled;this.started=started;
    }

    private List<Plan> validate(List<ToolCall> calls,String defaultZone){
        if(calls.isEmpty()||results.size()+calls.size()>4)throw new IllegalArgumentException();
        var batch=new ArrayList<Plan>();
        for(var call:calls){
            com.jellyai.context.SyntheticContext.validateInput(call.id());
            if(call.id().length()>128||!ids.add(call.id())||call.arguments()==null)throw new IllegalArgumentException();
            if(!"get_time".equals(call.name())){
                var projected=life.project(work,call);
                if(projected==null||!projections.add(projected.name()+new TreeMap<>(projected.fields())))throw new IllegalArgumentException();
                batch.add(projected);
                continue;
            }
            if(!Set.of("timezone").containsAll(call.arguments().keySet()))throw new IllegalArgumentException();
            var value=call.arguments().getOrDefault("timezone",defaultZone);
            if(!(value instanceof String zone)||!ZoneId.getAvailableZoneIds().contains(zone)
                    ||!zones.add(ZoneId.of(zone).normalized()))throw new IllegalArgumentException();
            batch.add(new TimeCall(call.id(),ZoneId.of(zone)));
        }
        return batch;
    }

    void run(Result response){
        var request=work.envelope();
        long epoch=life.offlineEpoch(work);
        for(int round=1;round<=4;round++){
            var usage=response==null?null:response.usage();
            int bytes=response==null||response.text()==null?0:response.text().getBytes(StandardCharsets.UTF_8).length;
            boolean proposal=response!=null&&response.kind()==Kind.TOOL_BATCH;
            if(proposal||response!=null&&!response.calls().isEmpty())bytes+=JSON.writeValueAsBytes(response.calls()).length;
            var proof=new AttemptLifecycle.CallProof(work.claim(),work.reservationId(),round,epoch,
                RecallCatalog.digest(request.serialized()),request.units(),bytes,usage==null?null:usage.proofId());
            if(response==null||response.kind()==null||!proposal&&!response.calls().isEmpty()
                    ||bytes>2000||usage==null||usage.kind()==null
                    ||usage.kind()==UsageKind.KNOWN&&(usage.proofId()==null
                    ||!Objects.equals(usage.inputUnits(),request.units())||!Objects.equals(usage.outputUnits(),bytes))
                    ||proposal&&usage.kind()!=UsageKind.KNOWN){
                life.rejectObserved(work,proof,bytes>2000?"BUDGET_EXCEEDED":"INTERNAL_ERROR");
                return;
            }
            if(!proposal){
                if(round==1)life.finish(work,response,System.nanoTime()-started);
                else if(!life.finishContinuation(work,proof,response,System.nanoTime()-started)){
                    if(usage.kind()==UsageKind.KNOWN)life.reconcileContinuation(proof);
                    life.failOffline(work,"INTERNAL_ERROR");
                }
                return;
            }
            if(!life.recordProposal(work,proof,response))return;
            if(cancelled.getAsBoolean())return;
            if(round==4){life.failOffline(work,"BUDGET_EXCEEDED");return;}
            try{
                var zone=JSON.readTree(request.serialized()).get("runtime").get("timezone").asString();
                var batch=validate(response.calls(),zone);
                for(var call:batch){
                    var result=call instanceof TimeCall time?life.localTime(work,proof,time,results.size()+1,timeSource)
                        :life.external(work,proof,(SyntheticTools.Request)call,results.size()+1,capture);
                    if(result==null)return;
                    results.add(result);
                }
                request=life.rebuild(work,proof,batch,results);
                if(request==null)return;
            }catch(IllegalArgumentException invalid){
                life.failOffline(work,"UNEXPECTED_TOOL_PROPOSAL");
                return;
            }
            Envelope next=request;
            var task=new FutureTask<>(()->gateway.generate(next,work.deadline(),cancelled));
            if(!life.initiateContinuation(work,proof,next,task))return;
            try{response=task.get();}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}
            catch(ExecutionException failed){life.failOffline(work,"INTERNAL_ERROR");return;}
        }
    }
}
