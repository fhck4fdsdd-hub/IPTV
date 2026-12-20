package at.nightwave.iptv;

import javax.crypto.spec.SecretKeySpec;
import javax.crypto.SecretKey;
import java.io.*;
import java.util.Arrays;
import java.security.SecureRandom;

public final class CatalogCodecTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void invalid(byte[] data,SecretKey key,byte[] binding,int max,String message)throws Exception{
        try{CatalogCodec.read(new ByteArrayInputStream(data),key,binding,max);throw new AssertionError(message);}
        catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        byte[] raw=new byte[32];new SecureRandom().nextBytes(raw);
        SecretKey key=new SecretKeySpec(raw,"AES");
        String secret="TEST-only-credential-do-not-store-as-plain-text";
        byte[] binding=CatalogCodec.binding("M3U_URL","https://example.test/playlist?password="+secret,"","");
        byte[] wrong=CatalogCodec.binding("M3U_URL","https://other.example.test/playlist","","");
        Content.Catalog cat=new Content.Catalog();cat.epgUrl="https://example.test/guide";cat.warnings.add("Test warning");
        int count=75000;
        for(int i=0;i<count;i++){
            Content.Kind kind=Content.Kind.values()[i%4];
            String url="https://example.test/"+i+"/stream?password="+secret;
            cat.items.add(new Content(kind,"id"+i,"Titel "+i,"Gruppe "+(i%100),"https://example.test/poster/"+i,url,"epg"+i,"Beschreibung "+i,"2026","8.4","90m",2,3));
        }
        long timestamp=System.currentTimeMillis();ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        CatalogCodec.write(bytes,key,binding,cat,timestamp);
        byte[] encrypted=bytes.toByteArray();cat=null;System.gc();
        check(!new String(encrypted,java.nio.charset.StandardCharsets.ISO_8859_1).contains(secret),"credential visible");
        CatalogCodec.Snapshot result=CatalogCodec.read(new ByteArrayInputStream(encrypted),key,binding,100000);
        check(result.timestamp==timestamp&&result.catalog.items.size()==count,"complete snapshot and timestamp");
        check(result.catalog.epgUrl.equals("https://example.test/guide")&&result.catalog.warnings.size()==1,"EPG and warnings retained");
        Content item=result.catalog.items.get(count-1);
        check(item.title.equals("Titel "+(count-1))&&item.url.endsWith(secret)&&item.season==2&&item.episode==3&&item.rating.equals("8.4"),"last full content preserved");
        result=null;System.gc();
        invalid(encrypted,key,wrong,100000,"different provider allowed");
        invalid(encrypted,key,binding,1000,"unsafe count allowed");
        byte[] tampered=encrypted.clone();tampered[tampered.length/2]^=1;invalid(tampered,key,binding,100000,"modified ciphertext allowed");
        invalid(Arrays.copyOf(encrypted,encrypted.length-9),key,binding,100000,"truncated file allowed");
        byte[] extra=Arrays.copyOf(encrypted,encrypted.length+1);invalid(extra,key,binding,100000,"trailing data allowed");
        byte[] otherKey=new byte[32];new SecureRandom().nextBytes(otherKey);invalid(encrypted,new SecretKeySpec(otherKey,"AES"),binding,100000,"wrong key allowed");
        System.out.printf("PASS: encrypted snapshot, %,d entries (%.2f MiB compressed and encrypted), full roundtrip, wrong provider/key, tampering, truncation and capacity validation%n",count,encrypted.length/1048576d);
    }
}
