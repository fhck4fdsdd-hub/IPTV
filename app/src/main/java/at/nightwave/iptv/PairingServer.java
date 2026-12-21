package at.nightwave.iptv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Consumer;

// One-time, local-only browser form. No provider credentials are included in the QR URL.
final class PairingServer implements Closeable {
    static final int VALID_MS=5*60*1000;
    private static final int MAX_FORM=24*1024;
    private final ServerSocket server;
    private final String origin,path;
    private final long deadline;
    private volatile boolean closed=false;
    private volatile Socket active;
    static final class Entry {
        final String mode,address,user,password;
        Entry(String m,String a,String u,String p){mode=m;address=a;user=u;password=p;}
    }
    PairingServer(Inet4Address address) throws IOException { this(address,VALID_MS); }
    PairingServer(Inet4Address address,int ttlMs) throws IOException {
        server=new ServerSocket();
        try {server.bind(new InetSocketAddress(address,0),4);server.setSoTimeout(800);}
        catch(IOException e){server.close();throw e;}
        byte[] bytes=new byte[24];new SecureRandom().nextBytes(bytes);
        StringBuilder token=new StringBuilder();for(byte b:bytes){int v=b&255;token.append("0123456789abcdef".charAt(v>>>4)).append("0123456789abcdef".charAt(v&15));}
        origin="http://"+address.getHostAddress()+":"+server.getLocalPort();
        path="/setup/"+token;deadline=System.nanoTime()+ttlMs*1000000L;
    }
    private byte[] secret;
    String secureCode(){
        secret=new byte[32];new SecureRandom().nextBytes(secret);
        return "NW1:"+url()+"#"+Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }
    static byte[] encrypt(byte[] key,String url,byte[] form)throws Exception{
        javax.crypto.Cipher cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,new javax.crypto.spec.SecretKeySpec(key,"AES"));
        cipher.updateAAD(url.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        data.write(cipher.getIV());data.write(cipher.doFinal(form));return data.toByteArray();
    }
    private byte[] decrypt(byte[] data)throws Exception{
        javax.crypto.Cipher cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE,new javax.crypto.spec.SecretKeySpec(secret,"AES"),new javax.crypto.spec.GCMParameterSpec(128,data,0,12));
        cipher.updateAAD(url().getBytes(StandardCharsets.UTF_8));
        return cipher.doFinal(data,12,data.length-12);
    }
    String url(){return origin+path;}
    void serve(Consumer<Entry> received,Runnable expired) {
        try {
            while(!closed&&System.nanoTime()<deadline) {
                try(Socket s=server.accept()) {
                    active=s;if(closed)break;
                    s.setSoTimeout(3500);
                    Entry entry=request(s);
                    if(entry!=null){close();received.accept(entry);return;}
                } catch(SocketTimeoutException ignored) {
                } catch(IOException ignored) {if(closed)break;}
                finally {active=null;}
            }
        }finally{
            boolean notify=!closed;close();
            if(notify)expired.run();
        }
    }
    @Override public void close() {
        closed=true;
        try{server.close();}catch(IOException ignored){}
        Socket s=active;if(s!=null)try{s.close();}catch(IOException ignored){}
    }
    private Entry request(Socket s)throws IOException {
        if(System.nanoTime()>=deadline) {reply(s,410,"text/plain; charset=utf-8","Diese Sitzung ist abgelaufen.");return null;}
        BufferedInputStream in=new BufferedInputStream(s.getInputStream());
        String start=line(in,4096);
        if(start==null)return null;
        String[] parts=start.split(" ");
        if(parts.length!=3||!parts[2].startsWith("HTTP/1.")){reply(s,400,"text/plain","Invalid request");return null;}
        Map<String,String> headers=new HashMap<>();
        int count=0,total=0;
        for(;;){
            String h=line(in,4096);if(h==null)return null;if(h.isEmpty())break;
            total+=h.length();if(++count>40||total>16384){reply(s,431,"text/plain","Headers too large");return null;}
            int colon=h.indexOf(':');if(colon<1){reply(s,400,"text/plain","Invalid request");return null;}
            String key=h.substring(0,colon).trim().toLowerCase(Locale.ROOT);
            if(headers.put(key,h.substring(colon+1).trim())!=null){reply(s,400,"text/plain","Invalid request");return null;}
        }
        // Reject unrelated hostnames, cross-origin submissions, and guessed/nonmatching session URLs.
        String host=origin.substring(7);
        if(!host.equalsIgnoreCase(headers.get("host"))||!path.equals(parts[1])){reply(s,404,"text/plain","Not found");return null;}
        if(secret==null && "GET".equals(parts[0])) {reply(s,200,"text/html; charset=utf-8",form(""));return null;}
        if(!"POST".equals(parts[0])) {reply(s,405,"text/plain","Method not allowed");return null;}
        String requestOrigin=headers.get("origin");
        if(requestOrigin!=null&&!origin.equals(requestOrigin)){reply(s,403,"text/plain","Forbidden");return null;}
        String contentType=headers.getOrDefault("content-type","");
        if(headers.containsKey("transfer-encoding")||!contentType.toLowerCase(Locale.ROOT).startsWith(secret==null?"application/x-www-form-urlencoded":"application/octet-stream")){reply(s,400,"text/plain","Invalid form");return null;}
        int length;
        try{length=Integer.parseInt(headers.getOrDefault("content-length","-1"));}catch(NumberFormatException e){length=-1;}
        if(length<1||length>MAX_FORM){reply(s,413,"text/plain","Form too large");return null;}
        byte[] data=new byte[length];int offset=0;
        while(offset<length){int n=in.read(data,offset,length-offset);if(n<0)return null;offset+=n;}
        if(System.nanoTime()>=deadline){reply(s,410,"text/plain","Expired");return null;}
        Entry entry;
        try{
            if(secret!=null)data=decrypt(data);
            Map<String,String> values=new HashMap<>();
            for(String field:new String(data,StandardCharsets.UTF_8).split("&")){
                int eq=field.indexOf('=');if(eq<0)continue;
                String key=URLDecoder.decode(field.substring(0,eq),"UTF-8");
                String value=URLDecoder.decode(field.substring(eq+1),"UTF-8");
                if(values.put(key,value)!=null)throw new IllegalArgumentException("Duplicate field");
            }
            String mode=values.getOrDefault("mode","");
            String addr=values.getOrDefault("address","").trim();
            String user=values.getOrDefault("user","").trim(),pass=values.getOrDefault("password","");
            if(addr.length()>16384||user.length()>1024||pass.length()>1024||!Network.webUrl(addr))throw new IllegalArgumentException("Invalid address");
            if("xtream".equals(mode)){
                URI u=URI.create(addr);
                if(user.isEmpty()||pass.isEmpty()||u.getRawQuery()!=null||u.getRawFragment()!=null)throw new IllegalArgumentException("Invalid login");
            }else if(!"m3u".equals(mode))throw new IllegalArgumentException("Invalid mode");
            else{user="";pass="";}
            entry=new Entry(mode,addr,user,pass);
        }catch(Exception e){reply(s,400,"text/html; charset=utf-8",form("Bitte prüfe Adresse und Zugangsdaten. Die Serveradresse für Xtream darf keine URL-Parameter enthalten."));return null;}
        reply(s,200,"text/html; charset=utf-8",page("<h1>Daten gesendet</h1><p>Wechsle nun zum Fernseher und bestätige dort mit <strong>Verbinden und Inhalte laden</strong>.</p><p>Du kannst dieses Browserfenster schließen.</p>"));
        return entry;
    }
    private static String line(InputStream in,int max)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        while(out.size()<=max){int b=in.read();if(b<0)return out.size()==0?null:out.toString("ISO-8859-1");if(b=='\n')return out.toString("ISO-8859-1");if(b!='\r')out.write(b);}
        throw new IOException("Header too long");
    }
    private static void reply(Socket socket,int status,String type,String body)throws IOException {
        byte[] b=body.getBytes(StandardCharsets.UTF_8);
        String reason=status==200?"OK":status==404?"Not Found":status==403?"Forbidden":status==405?"Method Not Allowed":status==410?"Gone":status==413?"Payload Too Large":status==431?"Request Header Fields Too Large":"Bad Request";
        OutputStream out=socket.getOutputStream();
        String header="HTTP/1.1 "+status+" "+reason+"\r\nContent-Type: "+type+"\r\nContent-Length: "+b.length+"\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));out.write(b);out.flush();
    }
    private String form(String error) {
        return page("<h1>Mit NightWave verbinden</h1><p>Gib die Daten deines IPTV-Anbieters ein. Sie werden nur an deinen Fernseher im lokalen Netzwerk gesendet. Diese Verbindung nutzt HTTP. Verwende nur dein vertrauenswürdiges Heimnetz.</p>"
        +(error.isEmpty()?"":"<p class='error'>"+error+"</p>")+
        "<section><h2>Xtream Codes</h2><form method='post' action='"+path+"' autocomplete='off'><input type='hidden' name='mode' value='xtream'>"
        +"<label>Serveradresse<input name='address' type='url' inputmode='url' placeholder='https://server.example:443' required maxlength='16384'></label>"
        +"<label>Benutzername<input name='user' required maxlength='1024' autocapitalize='none'></label>"
        +"<label>Passwort<input name='password' type='password' required maxlength='1024' autocomplete='new-password'></label>"
        +"<button type='submit'>Xtream-Daten an TV senden</button></form></section>"
        +"<section><h2>M3U-Link</h2><form method='post' action='"+path+"' autocomplete='off'><input type='hidden' name='mode' value='m3u'>"
        +"<label>Playlist-Adresse<input name='address' type='url' inputmode='url' placeholder='https://server.example/playlist.m3u' required maxlength='16384'></label><button type='submit'>M3U-Link an TV senden</button></form></section>");
    }
    private static String page(String content) {
        return "<!doctype html><html lang='de'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width, initial-scale=1'><title>NightWave IPTV</title><style>"
        +"*{box-sizing:border-box}body{margin:0;background:#0b111c;color:#f0f5f8;font:16px system-ui,sans-serif}main{max-width:520px;margin:auto;padding:24px 18px 42px}.brand{color:#42e8d0;font-weight:800;letter-spacing:.1em}h1{font-size:27px;margin:12px 0}h2{font-size:20px;margin:0 0 15px}p{color:#9aafbf;line-height:1.55}section{background:#142130;border:1px solid #263848;border-radius:16px;padding:20px;margin:18px 0}label{display:block;color:#f0f5f8;margin:13px 0}input{width:100%;margin-top:7px;padding:13px;font:inherit;background:#0b111c;border:1px solid #46586a;color:white;border-radius:9px}input:focus{outline:2px solid #42e8d0}button{width:100%;padding:14px;background:#42e8d0;color:#0b111c;border:0;border-radius:9px;font:700 16px system-ui;cursor:pointer;margin-top:8px}.error{color:#ffb5a7}</style></head><body><main><div class='brand'>NIGHTWAVE</div>"+content+"</main></body></html>";
    }
}
