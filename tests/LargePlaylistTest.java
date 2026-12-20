package at.nightwave.iptv;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.GZIPOutputStream;

public final class LargePlaylistTest {
    static void check(boolean c,String message){if(!c)throw new AssertionError(message);}
    static Content.Catalog parse(Path file,int limit)throws IOException{
        try(InputStream f=Files.newInputStream(file);Reader r=new InputStreamReader(Network.catalog(f),StandardCharsets.UTF_8)){
            return M3uParser.parse(r,"",limit);
        }
    }
    public static void main(String[] args)throws Exception{
        Path plain=Files.createTempFile("nightwave-large-", ".m3u"),zip=Files.createTempFile("nightwave-large-", ".m3u.gz");
        final int count=75000;
        try{
            String query="x".repeat(620);
            try(BufferedWriter w=Files.newBufferedWriter(plain,StandardCharsets.UTF_8)){
                w.write("#EXTM3U\n");
                for(int i=0;i<count;i++){
                    w.write("#EXTINF:-1 tvg-id=\"demo"+i+"\" group-title=\"Testgruppe\",Testkanal "+i+"\n");
                    w.write("https://example.test/live/"+i+".ts?buffer="+query+"\n");
                }
            }
            long bytes=Files.size(plain);check(bytes>40L*1024*1024,"fixture exceeds old limit");
            Content.Catalog c=parse(plain,100000);
            check(c.items.size()==count,"all large playlist entries: "+c.items.size()+" "+c.warnings);
            check(c.warnings.isEmpty(),"no truncation");
            check(c.items.get(count-1).title.equals("Testkanal "+(count-1)),"last entry imported");
            c=null;System.gc();
            try(InputStream f=Files.newInputStream(plain);OutputStream out=new GZIPOutputStream(Files.newOutputStream(zip))){f.transferTo(out);}
            c=parse(zip,100000);check(c.items.size()==count,"gzip large playlist");
            check(c.warnings.isEmpty(),"gzip no truncation");
            c=null;System.gc();
            Content.Catalog small=parse(plain,1000);check(small.items.size()==1000&&!small.warnings.isEmpty(),"explicit catalog safety warning");
            try(Reader r=new StringReader("#EXTM3U\n"+"x".repeat(70000))){M3uParser.parse(r,"",1000);throw new AssertionError("reject pathological line");}catch(IOException expected){}
            System.out.printf("PASS: large M3U %.1f MiB, %d unique entries, plain and gzip; explicit memory limit and oversized-line tests%n",bytes/1048576d,count);
        }finally{Files.deleteIfExists(plain);Files.deleteIfExists(zip);}
    }
}
