package at.nightwave.iptv;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.GZIPOutputStream;

public final class NetworkImportTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void sleep(long ms){try{Thread.sleep(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    static final String M3U="#EXTM3U\n#EXTINF:-1,Demo\nrelative.ts\n";
    static void reply(HttpExchange e,int status,String message)throws IOException{
        byte[] b=message.getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(status,b.length);try(OutputStream out=e.getResponseBody()){out.write(b);}
    }
    static void failCode(String url,Network.ImportSession session,String expected)throws Exception{
        try(InputStream in=Network.open(url,session,"Test-Liste")){Network.read(in,65536);throw new AssertionError("Expected "+expected);}
        catch(Network.Failure e){check(e.code.equals(expected),"Expected "+expected+", received "+e.code);check(!e.getMessage().contains("secret"),"message does not expose URL credentials");}
    }
    public static void main(String[] args)throws Exception{
        HttpServer http=HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),0),0);
        ExecutorService threads=Executors.newCachedThreadPool();http.setExecutor(threads);
        AtomicInteger retries=new AtomicInteger(),bodyCalls=new AtomicInteger(),authCalls=new AtomicInteger();
        AtomicReference<String> retryEncoding=new AtomicReference<>();
        http.createContext("/slow",e->{sleep(500);try{reply(e,200,M3U);}catch(IOException ignored){}finally{e.close();}});
        http.createContext("/retry",e->{int n=retries.incrementAndGet();if(n==1)sleep(700);else retryEncoding.set(e.getRequestHeaders().getFirst("Accept-Encoding"));try{reply(e,200,M3U);}catch(IOException ignored){}finally{e.close();}});
        http.createContext("/stall",e->{bodyCalls.incrementAndGet();try{e.sendResponseHeaders(200,0);OutputStream out=e.getResponseBody();out.write("#EXTM3U\n".getBytes(StandardCharsets.UTF_8));out.flush();sleep(900);out.write(M3U.getBytes(StandardCharsets.UTF_8));out.close();}catch(IOException ignored){}finally{e.close();}});
        http.createContext("/redirect",e->{e.getResponseHeaders().set("Location","/playlist/full.m3u");e.sendResponseHeaders(302,-1);e.close();});
        http.createContext("/playlist/full.m3u",e->{try{reply(e,200,M3U);}finally{e.close();}});
        http.createContext("/loop",e->{e.getResponseHeaders().set("Location","/loop");e.sendResponseHeaders(307,-1);e.close();});
        http.createContext("/auth",e->{authCalls.incrementAndGet();try{reply(e,401,"Invalid");}finally{e.close();}});
        http.createContext("/gzip",e->{ByteArrayOutputStream b=new ByteArrayOutputStream();try(GZIPOutputStream gzip=new GZIPOutputStream(b)){gzip.write(M3U.getBytes(StandardCharsets.UTF_8));}e.getResponseHeaders().set("Content-Encoding","gzip");e.sendResponseHeaders(200,b.size());try(OutputStream out=e.getResponseBody()){b.writeTo(out);}finally{e.close();}});
        http.start();
        String base="http://127.0.0.1:"+http.getAddress().getPort();
        try{
            List<String> stages=new ArrayList<>();AtomicLong bytes=new AtomicLong();
            Network.ImportSession longWait=new Network.ImportSession(1000,1500,2,(stage,n,total)->{stages.add(stage);bytes.set(Math.max(bytes.get(),n));});
            check(Network.text(base+"/slow",65536,longWait,"M3U").equals(M3U),"slow header accepted");
            check(stages.stream().anyMatch(stage->stage.contains("Warte auf Serverantwort")),"waiting stage shown");
            check(bytes.get()>0,"download progress");
            Network.ImportSession retry=new Network.ImportSession(1000,250,2,(s,n,t)->{});
            check(Network.text(base+"/retry",65536,retry,"M3U").equals(M3U),"retry succeeds after header timeout");
            check(retries.get()==2&&"identity".equals(retryEncoding.get()),"one retry uses identity encoding");
            failCode(base+"/stall?password=secret",new Network.ImportSession(1000,250,2,null),"DOWNLOAD_TIMEOUT");
            check(bodyCalls.get()==1,"no retry after download begins");
            failCode(base+"/auth?password=secret",new Network.ImportSession(1000,500,2,null),"HTTP_401");
            check(authCalls.get()==1,"authentication failure not retried");
            try(Network.Response response=Network.open(base+"/redirect",new Network.ImportSession(1000,1000,1,null),"M3U");Reader r=new InputStreamReader(Network.catalog(response),StandardCharsets.UTF_8)){
                check(response.effectiveUrl.endsWith("/playlist/full.m3u"),"final redirect URL retained");
                Content.Catalog cat=M3uParser.parse(r,response.effectiveUrl);
                check(cat.items.get(0).url.equals(base+"/playlist/relative.ts"),"relative stream uses redirected base");
            }
            failCode(base+"/loop",new Network.ImportSession(1000,1000,1,null),"REDIRECT");
            check(Network.text(base+"/gzip",65536,new Network.ImportSession(1000,1000,1,null),"M3U").equals(M3U),"gzip response decoded");
            Network.XtreamLogin credentials=Network.xtreamFromM3u("https://example.test:8443/path/get.php?username=M%C3%BCller&password=p%2Ba%26s&type=m3u");
            check(credentials!=null&&credentials.server.equals("https://example.test:8443/path")&&credentials.user.equals("Müller")&&credentials.password.equals("p+a&s"),"Xtream fall back parses URL safely");
            check(Network.xtreamFromM3u("https://example.test/playlist.m3u")==null,"reject unrelated playlist");
            check(Network.xtreamFromM3u("https://example.test/get.php?username=x&username=y&password=z")==null,"reject ambiguous fields");
            Network.ImportSession cancelled=new Network.ImportSession(1000,1500,2,null);cancelled.cancel();
            try{Network.open(base+"/slow",cancelled,"M3U");throw new AssertionError("cancelled request opened");}catch(InterruptedIOException expected){}
            System.out.println("PASS: delayed reply, download progress, single retry, download timeout, auth error, redirects, gzip, URL-to-Xtream and cancellation");
        }finally{http.stop(0);threads.shutdownNow();}
    }
}
