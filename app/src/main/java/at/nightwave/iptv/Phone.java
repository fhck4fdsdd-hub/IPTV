package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.widget.*;
import java.util.Base64;
import java.io.*;
import java.net.*;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.QRCodeReader;

final class Phone {
    static final int PICK=319;
    static void choose(MainActivity host){
        try{host.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),PICK);}
        catch(Exception e){host.toast("Keine Bildauswahl verfügbar");}
    }
    static void read(MainActivity host,Uri photo){
        new Thread(()->{
            try{
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(InputStream in=host.getContentResolver().openInputStream(photo)){BitmapFactory.decodeStream(in,null,options);}
                options.inJustDecodeBounds=false;options.inSampleSize=1;
                while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>1900)options.inSampleSize*=2;
                Bitmap image;
                try(InputStream in=host.getContentResolver().openInputStream(photo)){image=BitmapFactory.decodeStream(in,null,options);}
                int w=image.getWidth(),h=image.getHeight();int[] pixels=new int[w*h];
                image.getPixels(pixels,0,w,0,0,w,h);image.recycle();
                BinaryBitmap data=new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w,h,pixels)));
                String code=new QRCodeReader().decode(data).getText();
                if(!code.matches("NW1:http://[0-9.]{7,15}:[0-9]{1,5}/setup/[0-9a-f]{48}#[A-Za-z0-9_-]{43}"))throw new IOException();
                String address=code.substring(4,code.indexOf('#'));
                URL url=new URL(address);
                if(!InetAddress.getByName(url.getHost()).isSiteLocalAddress())throw new IOException();
                byte[] key=Base64.getUrlDecoder().decode(code.substring(code.indexOf('#')+1));
                host.runOnUiThread(()->{if(!host.isDestroyed())form(host,url,key);});
            }catch(Exception e){host.runOnUiThread(()->host.toast("Kein gültiger TV-Code. Foto enger zuschneiden."));}
        },"NightWave-QR").start();
    }
    static void form(MainActivity host,URL url,byte[] key){
        LinearLayout form=host.vertical();form.setPadding(30,10,30,10);
        EditText server=host.field("Server oder M3U-Link","",129),user=host.field("Benutzer · leer für M3U","",1),password=host.field("Passwort","",129);
        form.addView(server);form.addView(user);form.addView(password);
        ScrollView scroll=new ScrollView(host);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("An TV "+url.getHost()+" senden")
            .setMessage("Nur eigene, gerade am TV erzeugte Codes verwenden. Lösche das Foto danach.")
            .setView(scroll).setNegativeButton("Zurück",null).setPositiveButton("Verschlüsselt senden",(d,w)->{
                String address=server.getText().toString().trim(),login=user.getText().toString().trim();
                String body="mode="+(login.isEmpty()?"m3u":"xtream")+"&address="+Network.encode(address)+"&user="+Network.encode(login)+"&password="+Network.encode(password.getText().toString());
                new Thread(()->{
                    HttpURLConnection http=null;
                    try{
                        byte[] bytes=PairingServer.encrypt(key,url.toString(),body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        http=(HttpURLConnection)url.openConnection(Proxy.NO_PROXY);
                        http.setConnectTimeout(5000);http.setReadTimeout(5000);http.setInstanceFollowRedirects(false);
                        http.setRequestMethod("POST");http.setDoOutput(true);http.setFixedLengthStreamingMode(bytes.length);
                        http.setRequestProperty("Content-Type","application/octet-stream");
                        try(OutputStream out=http.getOutputStream()){out.write(bytes);}
                        if(http.getResponseCode()!=200)throw new IOException();
                        host.runOnUiThread(()->host.toast("Am Fernseher bestätigen"));
                    }catch(Exception e){host.runOnUiThread(()->host.toast("Übertragung fehlgeschlagen. Code und Eingaben prüfen."));}
                    finally{if(http!=null)http.disconnect();}
                },"NightWave-Send").start();
            }).create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
    }
}
