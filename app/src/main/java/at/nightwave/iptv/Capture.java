package at.nightwave.iptv;

import java.io.*;
import java.util.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Copies unencrypted MPEG-TS, including sequential TS segments in live HLS. */
final class Capture {
    final Network.ImportSession session=new Network.ImportSession(null);
    private final byte[] block=new byte[65536];
    private long written;
    void stop(){session.cancel();}
    long bytes(){return written;}
    void run(String url,File file)throws Exception{
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file),65536);
            Network.Response source=Network.open(url,session,"Aufnahme")){
            BufferedInputStream in=new BufferedInputStream(source);
            in.mark(16);
            int first=in.read();in.reset();
            if(first=='#' || first==239)hls(source.effectiveUrl,in,out,file);
            else copy(in,out,file);
        }
    }
    private void copy(InputStream in,OutputStream out,File file)throws IOException{
        DataInputStream data=new DataInputStream(in);
        data.readFully(block,0,376);
        if(block[0]!=0x47 || block[188]!=0x47)throw new IOException("Kein MPEG-TS");
        int count=376;
        long check=0;
        while(count>0){
            session.check();
            if(written>=check){
                if(file.getUsableSpace()<128L*1024*1024)throw new IOException("Speicher knapp");
                check=written+4194304;
            }
            out.write(block,0,count);written+=count;
            count=data.read(block);
        }
    }
    private static String resolve(String base,String path)throws IOException{
        String result=URI.create(base).resolve(path).toString();
        if(!Network.webUrl(result))throw new IOException("Ungültige Adresse");
        return result;
    }
    private void hls(String base,InputStream input,OutputStream out,File file)throws Exception{
        long last=-1;
        int redirects=0;
        while(true){
            session.check();
            List<String> urls=new ArrayList<>();
            boolean master=false,finished=false,sequenceKnown=false;
            long sequence=0;
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
                String line=reader.readLine();
                if(line==null || !line.replace("\uFEFF","").startsWith("#EXTM3U"))throw new IOException();
                int lines=0;
                while((line=reader.readLine())!=null){
                    session.check();
                    if(++lines>12000 || line.length()>16384)throw new IOException();
                    line=line.trim();
                    if(line.startsWith("#EXT-X-KEY:") && !line.contains("METHOD=NONE") ||
                        line.startsWith("#EXT-X-MAP:") || line.startsWith("#EXT-X-BYTERANGE:") ||
                        line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO") && line.contains("URI="))
                        throw new IOException("Nicht unterstützte Playlist");
                    if(line.startsWith("#EXT-X-STREAM-INF:"))master=true;
                    if(line.startsWith("#EXT-X-MEDIA-SEQUENCE:")){
                        sequence=Long.parseLong(line.substring(line.indexOf(':')+1).trim());sequenceKnown=true;
                    }
                    if(line.equals("#EXT-X-ENDLIST"))finished=true;
                    if(!line.isEmpty() && !line.startsWith("#"))urls.add(resolve(base,line));
                }
            }
            if(urls.isEmpty())throw new IOException();
            if(master){
                if(++redirects>3)throw new IOException();
                base=urls.get(0);
            }else{
                if(!sequenceKnown && !finished)throw new IOException();
                int start=last<0 && !finished?urls.size()-1:0;
                for(int n=start;n<urls.size();n++){
                    if(sequence+n<=last)continue;
                    try(InputStream segment=Network.open(urls.get(n),session,"Aufnahme")){
                        copy(segment,out,file);
                    }
                    last=sequence+n;
                }
                if(finished)return;
                Thread.sleep(2000);
            }
            Network.Response next=Network.open(base,session,"Aufnahme");
            input=next;base=next.effectiveUrl;
        }
    }
}
