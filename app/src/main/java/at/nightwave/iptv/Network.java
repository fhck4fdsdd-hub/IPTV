package at.nightwave.iptv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SSLException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Call;
import okhttp3.EventListener;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.ResponseBody;

final class Network {
    static final long MAX_CATALOG_BYTES=512L*1024L*1024L;
    static final int CATALOG_CONNECT_MS=30000,CATALOG_READ_MS=180000;
    // Independent implementation using the published OkHttp library. Reuse its connection pool.
    private static final OkHttpClient HTTP=new OkHttpClient.Builder()
        .connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(true).build();
    static String encode(String v) {
        try { return URLEncoder.encode(v,"UTF-8"); } catch(Exception e) { throw new IllegalArgumentException(e); }
    }
    static String segment(String v) { return encode(v).replace("+","%20"); }
    static volatile boolean allowHttp;
    static boolean permitted(String url){return permitted(url,allowHttp);}
    static boolean permitted(String url,boolean http){
        if(!webUrl(url))return false;
        String host=URI.create(url).getHost();
        return http || url.regionMatches(true,0,"https://",0,8) ||
            "127.0.0.1".equals(host) || "[::1]".equals(host);
    }
    static boolean webUrl(String value) {
        try { URI u=URI.create(value); return ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme())) && u.getHost()!=null && u.getUserInfo()==null; }
        catch(Exception e) { return false; }
    }
    interface Observer { void status(String phase,long bytes,long total); }
    static final class ImportSession {
        final int connectMs,readMs,attempts;
        private final Observer observer;
        boolean http=allowHttp;
        private volatile boolean cancelled;
        private Runnable active;
        ImportSession(Observer observer){this(CATALOG_CONNECT_MS,CATALOG_READ_MS,2,observer);}
        ImportSession(int connectMs,int readMs,int attempts,Observer observer){this.connectMs=connectMs;this.readMs=readMs;this.attempts=attempts;this.observer=observer;}
        void check() throws InterruptedIOException {
            if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import abgebrochen.");
        }
        synchronized void register(Runnable cancelHandle)throws InterruptedIOException {check();active=cancelHandle;}
        synchronized void release(Runnable cancelHandle){if(active==cancelHandle)active=null;}
        void cancel(){
            final Runnable cancelHandle;
            synchronized(this){cancelled=true;cancelHandle=active;active=null;}
            if(cancelHandle!=null){try{cancelHandle.run();}catch(RuntimeException ignored){}}
        }
        void report(String phase,long bytes,long total){if(!cancelled&&observer!=null)observer.status(phase,bytes,total);}
    }
    static final class Failure extends IOException {
        final String code;final boolean retryable;
        Failure(String code,String text,boolean retryable,Throwable cause){super(text,cause);this.code=code;this.retryable=retryable;}
    }
    static final class Response extends FilterInputStream {
        final String effectiveUrl;
        Response(InputStream source,String effectiveUrl){super(source);this.effectiveUrl=effectiveUrl;}
    }
    static Failure timeout(String stage,ImportSession session,Throwable cause) {
        int seconds=(session==null?30000:session.readMs)/1000;
        if(stage.equals("connect"))return new Failure("CONNECT_TIMEOUT","Verbindung zum Anbieter konnte nicht aufgebaut werden (Zeitlimit). Prüfe Internet und Serveradresse.",true,cause);
        if(stage.equals("header"))return new Failure("RESPONSE_TIMEOUT","Der Anbieter hat innerhalb von "+seconds+" Sekunden keine Antwort gesendet. Bitte erneut versuchen oder Xtream Codes verwenden.",true,cause);
        return new Failure("DOWNLOAD_TIMEOUT","Der Download wurde unterbrochen: "+seconds+" Sekunden ohne weitere Daten. Bitte erneut versuchen oder Xtream Codes verwenden.",false,cause);
    }
    static Failure httpFailure(int status){
        String text;
        switch(status){
            case 401: text="HTTP 401: Anmeldung nicht akzeptiert. Bitte Zugangsdaten prüfen.";break;
            case 403: text="HTTP 403: Der Anbieter lehnt den Zugriff ab. Bitte Konto und Anbieter prüfen.";break;
            case 404: text="HTTP 404: Die Playlist oder der API-Endpunkt wurde nicht gefunden.";break;
            case 429: text="HTTP 429: Zu viele Anfragen. Bitte etwas warten und erneut versuchen.";break;
            default: text="Serverantwort HTTP "+status+". "+(status>=500?"Der Anbieter hat einen Serverfehler gemeldet.":"Bitte Adresse und Zugang prüfen.");
        }
        return new Failure("HTTP_"+status,text,false,null);
    }
    static Failure networkFailure(IOException e,String stage,ImportSession session){
        if(e instanceof Failure)return (Failure)e;
        if(e instanceof SocketTimeoutException)return timeout(stage,session,e);
        if(e instanceof UnknownHostException)return new Failure("DNS","Der Servername konnte nicht aufgelöst werden. Prüfe Internetverbindung und Serveradresse.",false,e);
        if(e instanceof SSLException)return new Failure("TLS","Die sichere HTTPS-Verbindung konnte nicht hergestellt werden. Prüfe Serveradresse, Zertifikat sowie Datum und Uhrzeit des Geräts.",false,e);
        if(e instanceof ConnectException)return new Failure("CONNECT","Der Anbieter ist auf dieser Adresse oder diesem Port nicht erreichbar.",false,e);
        if(e instanceof InterruptedIOException&&Thread.currentThread().isInterrupted())return new Failure("CANCELLED","Import abgebrochen.",false,e);
        return new Failure("NETWORK","Die Netzwerkverbindung wurde unterbrochen. Bitte erneut versuchen.",!stage.equals("body"),e);
    }
    static String errorMessage(Throwable e){
        if(e instanceof Failure)return e.getMessage();
        if(e instanceof SocketTimeoutException)return "Zeitlimit beim Laden erreicht. Bitte erneut versuchen.";
        if(e instanceof InterruptedIOException)return "Import abgebrochen.";
        if(e instanceof java.util.zip.ZipException)return "Die komprimierte Playlist konnte nicht gelesen werden.";
        if(e instanceof FileNotFoundException)return "Datei nicht verfügbar. Bitte erneut auswählen.";
        // Only project-generated, fixed messages; never echo arbitrary URL/provider errors.
        String msg=e.getMessage();
        if(e instanceof IOException&&msg!=null&&!msg.contains("://")&&msg.length()<320&&
            (msg.equals("Die Liste enthält keine abspielbaren Einträge.")||msg.startsWith("Der Anbieter konnte keine Inhalte laden.")||
             msg.equals("Datei nicht verfügbar. Bitte erneut auswählen.")||msg.equals("Anmeldung fehlgeschlagen. Zugangsdaten prüfen.")||
             msg.equals("Das Anbieterkonto ist nicht aktiv.")||msg.equals("Die entpackte Liste überschreitet das Sicherheitslimit von 512 MiB.")||
             msg.equals("Eine Zeile der M3U-Datei ist ungewöhnlich lang.")||msg.equals("Datei ist zu groß.")))return msg;
        return "Anbieter konnte nicht verarbeitet werden. Adresse, Zugangsdaten und Netzwerk prüfen.";
    }
    // A normal short request is still used for images, details and schedule.
    static Response open(String u)throws IOException{return open(u,null,"Daten");}
    static Response open(String u,ImportSession session,String label)throws IOException {
        if(!webUrl(u))throw new Failure("ADDRESS","Ungültige HTTP(S)-Adresse.",false,null);
        int attempts=session==null?1:session.attempts;
        for(int attempt=1;attempt<=attempts;attempt++){
            if(session!=null)session.check();
            try{return openAttempt(u,session,label,attempt);}
            catch(Failure failure){
                if(session==null||!failure.retryable||attempt==attempts)throw failure;
                session.check();session.report(label+": keine Antwort – einmaliger erneuter Versuch …",0,-1);
                try{Thread.sleep(1500);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("Import abgebrochen.");}
            }
        }
        throw new AssertionError("unreachable");
    }
    private static Response openAttempt(String address,ImportSession session,String label,int attempt)throws IOException{
        String current=address;
        for(int redirects=0;redirects<=5;redirects++){
            if(session!=null)session.check();
            if(!permitted(current,session==null?allowHttp:session.http))throw new Failure("HTTPS","HTTP ist gesperrt. Prüfe die Adresse oder öffne Datenschutz & Sicherheit.",false,null);
            final AtomicReference<String> stage=new AtomicReference<>("connect");
            OkHttpClient client=HTTP.newBuilder()
                .connectTimeout(session==null?15000:session.connectMs,TimeUnit.MILLISECONDS)
                .readTimeout(session==null?30000:session.readMs,TimeUnit.MILLISECONDS)
                .eventListener(new EventListener(){
                    @Override public void requestHeadersEnd(Call call,Request request){
                        stage.set("header");
                        if(session!=null)session.report(label+": Warte auf Serverantwort …",0,-1);
                    }
                }).build();
            Request request;
            try{
                // OkHttp's genuine default user agent is used; no other app identity is copied.
                request=new Request.Builder().url(current).header("Accept","*/*")
                    .header("Accept-Encoding",attempt>1?"identity":"gzip").get().build();
            }catch(IllegalArgumentException e){throw new Failure("ADDRESS","Ungültige HTTP(S)-Adresse.",false,e);}
            Call call=client.newCall(request);
            final Runnable cancelHandle=call::cancel;
            okhttp3.Response response=null;boolean transferred=false;
            try{
                if(session!=null){session.register(cancelHandle);session.report(label+": Verbindung zum Server …",0,-1);}
                response=call.execute();
                int status=response.code();
                if(status==301||status==302||status==303||status==307||status==308){
                    String location=response.header("Location");
                    if(location==null||redirects==5)throw new Failure("REDIRECT","Zu viele oder ungültige Server-Weiterleitungen.",false,null);
                    String next;
                    try{next=new URL(new URL(current),location).toString();}catch(Exception e){throw new Failure("REDIRECT","Ungültige Server-Weiterleitung.",false,e);}
                    if(!webUrl(next))throw new Failure("REDIRECT","Der Anbieter hat auf eine nicht unterstützte Adresse weitergeleitet.",false,null);
                    if(current.toLowerCase(Locale.ROOT).startsWith("https://")&&next.toLowerCase(Locale.ROOT).startsWith("http://"))
                        throw new Failure("REDIRECT_SECURITY","Eine sichere HTTPS-Adresse wurde auf unverschlüsseltes HTTP umgeleitet. Bitte eine passende Anbieteradresse verwenden.",false,null);
                    current=next;continue;
                }
                if(status<200||status>=300)throw httpFailure(status);
                stage.set("body");
                final ResponseBody body=response.body();if(body==null)throw new Failure("EMPTY","Der Anbieter hat keine Daten gesendet.",false,null);
                final long length=body.contentLength();
                final InputStream raw=body.byteStream();
                final okhttp3.Response owningResponse=response;
                if(session!=null)session.report(label+": Daten werden empfangen …",0,length);
                InputStream owned=new FilterInputStream(raw){
                    long received,lastReport;
                    private void progress(int count)throws IOException{
                        if(session==null)return;session.check();
                        if(count>0)received+=count;
                        long now=System.nanoTime();
                        if(count<0||now-lastReport>=500000000L){lastReport=now;session.report(label+": Daten werden empfangen …",received,length);}
                    }
                    @Override public int read()throws IOException{
                        try{if(session!=null)session.check();int n=in.read();progress(n<0?-1:1);return n;}
                        catch(IOException e){if(session!=null)session.check();throw networkFailure(e,"body",session);}
                    }
                    @Override public int read(byte[] b,int off,int len)throws IOException{
                        try{if(session!=null)session.check();int n=in.read(b,off,len);progress(n);return n;}
                        catch(IOException e){if(session!=null)session.check();throw networkFailure(e,"body",session);}
                    }
                    @Override public void close()throws IOException{try{super.close();}finally{if(session!=null)session.release(cancelHandle);owningResponse.close();}}
                };
                InputStream decoded=owned;
                if("gzip".equalsIgnoreCase(response.header("Content-Encoding"))){
                    try{decoded=new GZIPInputStream(owned,32768);}catch(IOException e){owned.close();throw e;}
                }
                transferred=true;
                return new Response(decoded,response.request().url().toString());
            }catch(IOException e){
                if(session!=null)session.check();throw networkFailure(e,stage.get(),session);
            }finally{
                if(!transferred){if(session!=null)session.release(cancelHandle);if(response!=null)response.close();else call.cancel();}
            }
        }
        throw new Failure("REDIRECT","Zu viele Server-Weiterleitungen.",false,null);
    }
    static byte[] bytes(String u,int max)throws IOException{return bytes(u,max,null,"Daten");}
    static byte[] bytes(String u,int max,ImportSession session,String label)throws IOException{
        try(InputStream in=open(u,session,label)){return read(in,max);}
    }
    static byte[] read(InputStream input,int max)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[16384];int n,total=0;
        while((n=input.read(buffer))!=-1){total+=n;if(total>max)throw new IOException("Datei ist zu groß.");out.write(buffer,0,n);}
        return out.toByteArray();
    }
    static String text(String u,int max)throws IOException{return text(u,max,null,"Daten");}
    static String text(String u,int max,ImportSession session,String label)throws IOException{return new String(bytes(u,max,session,label),StandardCharsets.UTF_8);}
    // Extract Xtream login fields locally only from a get.php playlist. Nothing is sent until the user confirms.
    static final class XtreamLogin{
        final String server,user,password;
        XtreamLogin(String s,String u,String p){server=s;user=u;password=p;}
    }
    static XtreamLogin xtreamFromM3u(String address){
        if(!webUrl(address))return null;
        try{
            URI uri=URI.create(address);String path=uri.getRawPath(),query=uri.getRawQuery();
            if(path==null||!path.toLowerCase(Locale.ROOT).endsWith("/get.php")||query==null)return null;
            String user=null,pass=null;
            for(String param:query.split("&")){
                int eq=param.indexOf('=');if(eq<0)continue;
                String name=URLDecoder.decode(param.substring(0,eq),"UTF-8");
                String value=URLDecoder.decode(param.substring(eq+1),"UTF-8");
                if(name.equalsIgnoreCase("username")){if(user!=null)return null;user=value;}
                if(name.equalsIgnoreCase("password")){if(pass!=null)return null;pass=value;}
            }
            if(user==null||pass==null||user.trim().isEmpty()||pass.isEmpty())return null;
            return new XtreamLogin(uri.getScheme()+"://"+uri.getRawAuthority()+path.substring(0,path.length()-8),user,pass);
        }catch(Exception e){return null;}
    }
    static InputStream unzipIfNeeded(InputStream raw)throws IOException{
        PushbackInputStream input=new PushbackInputStream(new BufferedInputStream(raw,32768),2);
        try{
            int a=input.read(),b=input.read();if(b!=-1)input.unread(b);if(a!=-1)input.unread(a);
            return a==31&&b==139?new GZIPInputStream(input,32768):input;
        }catch(IOException|RuntimeException e){input.close();throw e;}
    }
    static InputStream unzipIfNeeded(byte[] b)throws IOException{return unzipIfNeeded(new ByteArrayInputStream(b));}
    static InputStream limit(InputStream in,long max){
        return new FilterInputStream(in){
            private long total=0;
            private void count(long n)throws IOException{if(n>0){total+=n;if(total>max)throw new IOException("Die entpackte Liste überschreitet das Sicherheitslimit von 512 MiB.");}if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import abgebrochen.");}
            @Override public int read()throws IOException{int n=super.read();count(n<0?0:1);return n;}
            @Override public int read(byte[] b,int off,int len)throws IOException{int n=super.read(b,off,len);count(n);return n;}
        };
    }
    static InputStream catalog(InputStream source)throws IOException{return limit(unzipIfNeeded(source),MAX_CATALOG_BYTES);}
}
