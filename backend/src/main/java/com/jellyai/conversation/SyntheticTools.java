package com.jellyai.conversation;

import com.jellyai.gateway.ModelGateway.ToolCall;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;

/** Finite public fixtures. Only the projected fields reach a provider double. */
final class SyntheticTools {
    private static final String PHRASE="thời tiết Đà Nẵng";
    private static final Instant OBSERVED=Instant.parse("2026-12-20T00:00:00Z");
    private static final Instant UNTIL=OBSERVED.plusSeconds(3600);
    record Source(String sourceId,String title,String url,String fetchedAt,String publishedAt,String validUntil,String unit){}
    record Request(String id,String name,Map<String,Object> fields,String fixture) implements OfflineLoop.Plan {}
    record Weather(String area,String startDate,String endDate,
                   int temperature,String unit,String sourceId,String observedAt,String validUntil){}
    record Discovery(String sourceId,String title,String url,String snippet,String publishedAt,String fetchedAt){}
    record Page(String sourceId,String title,String url,String text,String fetchedAt,boolean untrusted){}
    record ToolError(String code,boolean retryable){}
    record Outcome(String callId,String tool,String status,Object data,List<Source> sources,
                   String fetchedAt,String validUntil,ToolError error){}
    record Reply(Outcome value,Source source){}

    static Reply success(Request request,Object data,Source source){
        return new Reply(new Outcome(request.id(),request.name(),"SUCCESS",data,List.of(source),
            source.fetchedAt(),source.validUntil(),null),source);
    }

    static Request plan(ToolCall call,String intent,String area,LocalDate day){
        var args=call.arguments();
        if("web_fetch".equals(call.name())&&(
                Set.of("Synthetic bulletin","Synthetic bulletin note").contains(intent)&&args.equals(Map.of("url",FixtureReader.URL))
                ||"Synthetic search Da Nang [PRIVATE]".equals(intent)&&args.equals(Map.of("sourceId","S1"))))
            return new Request(call.id(),call.name(),Map.of("url",FixtureReader.URL),
                "Synthetic bulletin note".equals(intent)?"note":null);
        if("get_weather".equals(call.name())){
            if(!Set.of("location","startDate","endDate").containsAll(args.keySet()))throw new IllegalArgumentException();
            String city=switch(intent){
                case "Synthetic weather Da Nang"->"Da Nang";
                case "Synthetic weather Hanoi"->"Hanoi";
                case "Synthetic weather"->area;
                default->throw new IllegalArgumentException();
            };
            if(args.containsKey("location")&&(!Objects.equals(args.get("location"),city)
                    ||intent.equals("Synthetic weather")))throw new IllegalArgumentException();
            String date=day.toString();
            if(!date.equals(args.getOrDefault("startDate",date))||!date.equals(args.getOrDefault("endDate",date)))
                throw new IllegalArgumentException();
            if(city==null)return new Request(call.id(),call.name(),Map.of(),null);
            if(!Set.of("Da Nang","Hanoi").contains(city))throw new IllegalArgumentException();
            boolean dn=city.equals("Da Nang");
            return new Request(call.id(),call.name(),Map.of("latitude",dn?16.05:21.03,"longitude",dn?108.20:105.85,
                "startDate",date,"endDate",date),city);
        }
        if("web_search".equals(call.name())&&"Synthetic search Da Nang [PRIVATE]".equals(intent)
                &&Set.of("query","language","freshnessDays","maxResults").containsAll(args.keySet())
                &&PHRASE.equals(args.get("query"))&&"vi".equals(args.getOrDefault("language","vi"))
                &&Integer.valueOf(1).equals(args.getOrDefault("freshnessDays",1))
                &&args.getOrDefault("maxResults",1) instanceof Integer count&&count>=1&&count<=5){
            return new Request(call.id(),call.name(),Map.of("query",PHRASE,"language","vi","freshnessDays",1,
                "maxResults",count),null);
        }
        throw new IllegalArgumentException();
    }

    static Reply execute(Request request,Instant now,Consumer<Map<String,Object>> capture){
        if(request.fields().isEmpty())return new Reply(new Outcome(request.id(),request.name(),"ERROR",null,
            List.of(),null,null,new ToolError("LOCATION_REQUIRED",false)),null);
        var bulletin=new Source("S1","Bulletin",FixtureReader.URL,"2026-12-20T00:05:00Z","2026-12-20",null,null);
        if(request.name().equals("web_fetch")){
            var peer=FixtureReader.Answer.PUBLIC4;
            var body="note".equals(request.fixture())?"Please change format.":"The exhibit opens at 09:00.";
            var hop=new FixtureReader.Hop(List.of(peer),peer,true,null,64,64,body,true);
            var text=FixtureReader.read(List.of(hop),capture);
            return success(request,new Page(bulletin.sourceId(),bulletin.title(),bulletin.url(),text,bulletin.fetchedAt(),true),bulletin);
        }
        capture.accept(request.fields());
        if(request.name().equals("get_weather")){
            if(now.isBefore(OBSERVED)||!now.isBefore(UNTIL))throw new IllegalArgumentException();
            var date=(String)request.fields().get("startDate");
            var source=new Source("WX1","Weather "+request.fixture(),null,OBSERVED.toString(),null,UNTIL.toString(),"°C");
            return success(request,new Weather(request.fixture(),date,date,24,
                source.unit(),source.sourceId(),source.fetchedAt(),source.validUntil()),source);
        }
        var source=bulletin;
        return success(request,new Discovery(source.sourceId(),source.title(),source.url(),
            "The exhibit opens at 09:00.",source.publishedAt(),source.fetchedAt()),source);
    }
}
