package dev.riye.toolscreen;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class NinjabrainApi implements AutoCloseable {
    private static final Gson JSON=new Gson();
    private final String base;
    private final Set<HttpURLConnection> connections=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    volatile String stronghold;
    volatile boolean streaming;
    volatile Runnable onUpdate=()->{};
    private String auxiliary="";
    private long nextAuxiliary;
    private String version="{}";
    private long nextVersion;

    NinjabrainApi(String base){
        URI uri=URI.create(base.trim());String host=uri.getHost();
        if(host==null||!(host.equalsIgnoreCase("localhost")||host.equals("127.0.0.1")||host.equals("::1")||host.equals("[::1]"))||!("http".equals(uri.getScheme())||"https".equals(uri.getScheme()))||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)throw new IllegalArgumentException("Use Ninjabrain Bot's local HTTP API address");
        String normalized=uri.toString();while(normalized.endsWith("/"))normalized=normalized.substring(0,normalized.length()-1);this.base=normalized;
    }

    private HttpURLConnection connect(String endpoint,boolean events)throws IOException{
        if(closed)throw new IOException("Connection closed");
        HttpURLConnection value=(HttpURLConnection)URI.create(base+"/api/v1/"+endpoint).toURL().openConnection(Proxy.NO_PROXY);
        value.setConnectTimeout(350);value.setReadTimeout(events?15000:600);value.setInstanceFollowRedirects(false);value.setRequestProperty("Accept",events?"text/event-stream":"application/json");connections.add(value);
        if(closed){connections.remove(value);value.disconnect();throw new IOException("Connection closed");}return value;
    }

    private void release(HttpURLConnection value){connections.remove(value);value.disconnect();}
    static String json(String body)throws IOException{try{return JSON.fromJson(body,JsonElement.class).toString();}catch(RuntimeException failure){throw new IOException("Invalid Ninjabrain API response",failure);}}
    static String objectJson(String body)throws IOException{String value=json(body);if(!JSON.fromJson(value,JsonElement.class).isJsonObject())throw new IOException("Expected a Ninjabrain object");return value;}
    String read(String endpoint,boolean required)throws IOException{
        HttpURLConnection value=null;
        try{
            value=connect(endpoint,false);if(value.getResponseCode()!=200)throw new IOException("Ninjabrain API returned "+value.getResponseCode());
            try(var input=value.getInputStream();var bytes=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int count;long deadline=System.nanoTime()+1_500_000_000L;while((count=input.read(buffer))!=-1){if(System.nanoTime()>deadline)throw new IOException("Ninjabrain response timed out");if(bytes.size()+count>65536)throw new IOException("Ninjabrain response exceeded the size limit");bytes.write(buffer,0,count);}String body=bytes.toString(StandardCharsets.UTF_8);return endpoint.equals("stronghold")?objectJson(body):json(body);
            }
        }catch(IOException failure){if(required)throw failure;return "{}";}finally{if(value!=null)release(value);}
    }

    String snapshot()throws IOException{
        long now=System.nanoTime();String primary=streaming?stronghold:null;if(primary==null)primary=read("stronghold",true);
        if(now>=nextVersion){version=read("version",false);nextVersion=now+30_000_000_000L;}
        if(now>=nextAuxiliary){StringBuilder extra=new StringBuilder();for(String endpoint:new String[]{"boat","blind","divine","information-messages"}){String key=endpoint.equals("information-messages")?"messages":endpoint;extra.append(",\"").append(key).append("\":").append(read(endpoint,false));}auxiliary=extra.toString();nextAuxiliary=now+1_000_000_000L;}
        return "{\"stronghold\":"+primary+auxiliary+",\"version\":"+version+"}";
    }

    void subscribe()throws IOException{
        HttpURLConnection value=connect("stronghold/events",true);
        try{
            if(value.getResponseCode()!=200||!String.valueOf(value.getContentType()).toLowerCase(java.util.Locale.ROOT).startsWith("text/event-stream"))return;
            try(var input=new InputStreamReader(value.getInputStream(),StandardCharsets.UTF_8)){
                StringBuilder line=new StringBuilder(),data=new StringBuilder();boolean first=true,carriageReturn=false;int character;
                while(!closed&&(character=input.read())!=-1){
                    if(first){first=false;if(character==0xfeff)continue;}
                    if(character=='\n'&&carriageReturn){carriageReturn=false;continue;}
                    carriageReturn=character=='\r';
                    if(character!='\n'&&character!='\r'){if(line.length()>=65536)throw new IOException("Event line exceeds the size limit");line.append((char)character);continue;}
                    if(line.length()==0){if(data.length()>0){stronghold=objectJson(data.toString());streaming=true;onUpdate.run();data.setLength(0);}}
                    else if(line.toString().startsWith("data:")){String part=line.substring(5);if(part.startsWith(" "))part=part.substring(1);if(data.length()+part.length()+1>65536)throw new IOException("Event exceeds the size limit");if(data.length()>0)data.append('\n');data.append(part);}
                    line.setLength(0);
                }
            }
        }finally{streaming=false;release(value);}
    }

    public void close(){closed=true;streaming=false;for(var value:connections)value.disconnect();connections.clear();}
}
