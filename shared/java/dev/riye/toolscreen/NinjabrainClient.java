package dev.riye.toolscreen;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class NinjabrainClient {
    private static ScheduledExecutorService executor;
    private static volatile NinjabrainApi api;
    private static volatile long generation;
    private static String address="",lastError="",lastPayload="";
    private static volatile long nextPoll;
    private static long nextSubscription;
    private static int failures;
    private static volatile NinjabrainApi subscribingApi;

    private NinjabrainClient(){}
    public static synchronized void start(){
        if(executor!=null)return;
        long session=++generation;
        executor=Executors.newScheduledThreadPool(2,task->{Thread thread=new Thread(task,"Macscreen Ninjabrain API");thread.setDaemon(true);return thread;});
        executor.scheduleWithFixedDelay(()->poll(session),0,100,TimeUnit.MILLISECONDS);
    }

    private static synchronized void poll(long session){
        if(session!=generation||executor==null)return;
        try{
            double[] settings=NativeBridge.snapshot();String requested=NativeBridge.option("ninja_url").trim();
            if(settings[134]<.5){if(api!=null){api.close();api=null;}nextPoll=0;report("Ninjabrain integration is disabled");return;}
            if(requested.equals(address)&&System.nanoTime()<nextPoll)return;
            if(api==null||!requested.equals(address)){if(api!=null)api.close();api=null;address=requested;api=new NinjabrainApi(requested);api.onUpdate=()->nextPoll=0;nextPoll=0;nextSubscription=0;failures=0;lastPayload="";}
            long now=System.nanoTime();if(now<nextPoll)return;
            String payload=api.snapshot();failures=0;nextPoll=System.nanoTime()+(long)settings[143]*1_000_000;
            if(session==generation&&(!payload.equals(lastPayload)||!lastError.isEmpty())){NativeBridge.ninjaUpdate(payload,"");lastPayload=payload;lastError="";}
            if(subscribingApi==null&&now>=nextSubscription){NinjabrainApi current=api;subscribingApi=current;nextSubscription=now+30_000_000_000L;executor.execute(()->{try{current.subscribe();}catch(Exception ignored){}finally{if(subscribingApi==current)subscribingApi=null;}});}
        }catch(IllegalArgumentException failure){nextPoll=System.nanoTime()+5_000_000_000L;report("Use Ninjabrain Bot's local HTTP API address");}
        catch(Exception failure){nextPoll=System.nanoTime()+Math.min(8_000_000_000L,250_000_000L<<Math.min(++failures,5));report("Ninjabrain Bot is offline. Start it and enable its local API.");}
    }
    private static void report(String error){if(!lastError.equals(error)){lastError=error;lastPayload="";NativeBridge.ninjaUpdate("",error);}}
    public static synchronized void close(){++generation;if(api!=null){api.close();api=null;}if(executor!=null){executor.shutdownNow();executor=null;}nextPoll=0;nextSubscription=0;lastError="";lastPayload="";failures=0;subscribingApi=null;}
}
