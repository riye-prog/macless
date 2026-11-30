package dev.riye.toolscreen;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class NinjabrainApiTest {
    private static int checks;
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);checks++;}
    public static void main(String[] args)throws Exception{
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var workers=Executors.newCachedThreadPool();server.setExecutor(workers);
        AtomicInteger requests=new AtomicInteger(),mode=new AtomicInteger(),escaped=new AtomicInteger();
        server.createContext("/escaped",exchange->{escaped.incrementAndGet();exchange.sendResponseHeaders(204,-1);exchange.close();});
        server.createContext("/api/v1/",exchange->{
            requests.incrementAndGet();String path=exchange.getRequestURI().getPath();
            if(path.endsWith("/events")){
                exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,0);
                try(var output=exchange.getResponseBody()){output.write("\ufeff: heartbeat\r\ndata: {\r\ndata: \"predictions\":[],\"resultType\":\"NONE\"}\r\n\r\n".getBytes(StandardCharsets.UTF_8));output.flush();try{Thread.sleep(250);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}}
            }else if(path.endsWith("/stronghold")&&mode.get()==1){exchange.getResponseHeaders().set("Location","/escaped");exchange.sendResponseHeaders(302,-1);exchange.close();}
            else if(path.endsWith("/stronghold")&&mode.get()==2){byte[] body=new byte[65537];exchange.sendResponseHeaders(200,body.length);try(var output=exchange.getResponseBody()){output.write(body);}}
            else{boolean primary=path.endsWith("/stronghold");byte[] body=(primary?"{\"predictions\":[]}":"unsupported").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(primary?200:404,body.length);try(var output=exchange.getResponseBody()){output.write(body);}}
        });
        server.start();String base="http://127.0.0.1:"+server.getAddress().getPort();
        try(var api=new NinjabrainApi(base)){
            check(api.snapshot().contains("\"stronghold\":{\"predictions\":[]}"),"required data survives missing optional endpoints");int first=requests.get();
            api.snapshot();check(requests.get()==first+1,"optional endpoints are cached");
            api.subscribe();check(api.stronghold.contains("NONE"),"SSE multiline CRLF and BOM parsed");
            check(!api.streaming,"disconnected stream falls back to polling");
            mode.set(1);boolean redirectRejected=false;try{api.read("stronghold",true);}catch(java.io.IOException expected){redirectRejected=true;}check(redirectRejected&&escaped.get()==0,"redirect is not followed");
            mode.set(2);boolean bounded=false;try{api.read("stronghold",true);}catch(java.io.IOException expected){bounded=true;}check(bounded,"response byte limit enforced");mode.set(0);
            boolean objectRequired=false;try{NinjabrainApi.objectJson("[]");}catch(java.io.IOException expected){objectRequired=true;}check(objectRequired,"reject non-object primary payload");
            api.close();boolean rejected=false;try{api.snapshot();}catch(java.io.IOException expected){rejected=true;}check(rejected,"closed API cannot reconnect");
            for(String address:new String[]{"https://example.com","http://localhost@evil.example","file:///tmp/test","http://127.0.0.1/?redirect=1"}){rejected=false;try{new NinjabrainApi(address);}catch(IllegalArgumentException expected){rejected=true;}check(rejected,"reject non-local or ambiguous address");}
        }finally{server.stop(0);workers.shutdownNow();workers.awaitTermination(2,TimeUnit.SECONDS);}
        System.out.println("MACLESS_NINJABRAIN_PASS checks="+checks);
    }
}
