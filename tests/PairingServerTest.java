package at.nightwave.iptv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;

public final class PairingServerTest {
    static void check(boolean c,String message){if(!c)throw new AssertionError(message);}
    static HttpURLConnection request(String url,String form,String origin)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(2500);
        if(form!=null){
            byte[] data=form.getBytes(StandardCharsets.UTF_8);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(data.length);
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            if(origin!=null)c.setRequestProperty("Origin",origin);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
        }
        return c;
    }
    static int status(String url,String form,String origin)throws Exception{
        HttpURLConnection c=request(url,form,origin);try{return c.getResponseCode();}finally{c.disconnect();}
    }
    static int foreignOrigin(String address)throws Exception {
        URL u=new URL(address);
        String body="mode=m3u&address=https%3A%2F%2Fexample.test";
        try(Socket socket=new Socket(u.getHost(),u.getPort())){
            socket.setSoTimeout(2500);
            String req="POST "+u.getPath()+" HTTP/1.1\r\nHost: "+u.getHost()+":"+u.getPort()+"\r\nOrigin: https://unrelated.test\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: "+body.getBytes(StandardCharsets.UTF_8).length+"\r\nConnection: close\r\n\r\n"+body;
            socket.getOutputStream().write(req.getBytes(StandardCharsets.UTF_8));socket.getOutputStream().flush();
            BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
            return Integer.parseInt(reader.readLine().split(" ")[1]);
        }
    }
    static void verifyQR(String url)throws Exception{
        BitMatrix code=new QRCodeWriter().encode(url,BarcodeFormat.QR_CODE,480,480);
        int[] pixels=new int[480*480];
        for(int y=0;y<480;y++)for(int x=0;x<480;x++)pixels[y*480+x]=code.get(x,y)?0xff000000:0xffffffff;
        Result result=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(480,480,pixels))));
        check(url.equals(result.getText()),"QR encodes and decodes actual one-time URL");
    }
    static void checkSession(boolean xtream)throws Exception{
        Inet4Address loopback=(Inet4Address)InetAddress.getByName("127.0.0.1");
        PairingServer server=new PairingServer(loopback,15000);
        AtomicReference<PairingServer.Entry> entry=new AtomicReference<>();
        CountDownLatch done=new CountDownLatch(1);
        Thread t=new Thread(()->server.serve(e->{entry.set(e);done.countDown();},done::countDown));
        t.start();
        try{
            String url=server.url();verifyQR(url);
            check(!url.contains("pass")&&!url.contains("username"),"QR contains no credentials");
            HttpURLConnection get=request(url,null,null);
            check(get.getResponseCode()==200,"form available");
            check("no-store".equals(get.getHeaderField("Cache-Control")),"no caching");
            String html=new String(get.getInputStream().readAllBytes(),StandardCharsets.UTF_8);get.disconnect();
            check(html.contains("Xtream Codes")&&html.contains("M3U-Link")&&html.contains("type='password'"),"both entry forms");
            check(status(url+"wrong",null,null)==404,"wrong token rejected");
            check(status(url,"mode=m3u&address=not-a-url",null)==400,"invalid address rejected");
            check(status(url,"mode=xtream&address=https%3A%2F%2Fexample.test&user=test",null)==400,"missing password rejected");
            check(foreignOrigin(url)==403,"foreign origin rejected");
            String form=xtream?"mode=xtream&address="+Network.encode("https://example.test:8443")+"&user="+Network.encode("Müller")+"&password="+Network.encode("p+a&s="):
                "mode=m3u&address="+Network.encode("https://example.test/get.php?user=abc&password=xyz&type=m3u");
            check(status(url,form,null)==200,"valid submission accepted");
            check(done.await(3,TimeUnit.SECONDS),"callback");
            PairingServer.Entry value=entry.get();check(value!=null,"entry received");
            check(xtream?value.user.equals("Müller")&&value.password.equals("p+a&s="):value.address.endsWith("&type=m3u")&&value.password.isEmpty(),"credentials/URL unchanged");
            t.join(3000);check(!t.isAlive(),"single-use server stopped");
            try{status(url,null,null);throw new AssertionError("port still active");}catch(IOException expected){}
        }finally{server.close();t.join(3000);}
    }
    public static void main(String[] args)throws Exception{
        checkSession(true);checkSession(false);
        PairingServer shortSession=new PairingServer((Inet4Address)InetAddress.getByName("127.0.0.1"),300);
        CountDownLatch expired=new CountDownLatch(1);
        Thread t=new Thread(()->shortSession.serve(e->{throw new AssertionError("expired entry");},expired::countDown));t.start();
        check(expired.await(3,TimeUnit.SECONDS),"timeout expires");t.join(3000);
        System.out.println("PASS: QR decoding, both pairing forms, token/validation/origin, one-time shutdown and expiration");
    }
}
