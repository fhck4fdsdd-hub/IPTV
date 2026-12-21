package at.nightwave.iptv;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.zip.*;

// Private, versioned catalog snapshots. Compress first, then authenticate/encrypt bounded chunks.
final class CatalogCodec {
    private static final byte[] MAGIC={'N','W','C','1'};
    private static final int CHUNK=65536,MAX_STRING=1024*1024,MAX_ENTRIES=350000;
    static final class Snapshot {
        final Content.Catalog catalog;final long timestamp;
        Snapshot(Content.Catalog c,long t){catalog=c;timestamp=t;}
    }
    static byte[] binding(String type,String address,String user,String password)throws GeneralSecurityException {
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        for(String s:new String[]{type,address,user,password}){
            byte[] b=s.getBytes(StandardCharsets.UTF_8);
            sha.update((byte)(b.length>>>24));sha.update((byte)(b.length>>>16));sha.update((byte)(b.length>>>8));sha.update((byte)b.length);sha.update(b);
        }
        return sha.digest();
    }
    static void write(OutputStream raw,SecretKey key,byte[] binding,Content.Catalog catalog,long timestamp)throws Exception {
        if(catalog.items.isEmpty()||catalog.items.size()>MAX_ENTRIES)throw new IOException("Invalid catalog count");
        raw.write(MAGIC);
        ChunksOut chunks=new ChunksOut(raw,key,binding);
        try(DataOutputStream out=new DataOutputStream(new GZIPOutputStream(chunks,32768))){
            out.writeLong(timestamp);string(out,catalog.epgUrl);
            int warnings=Math.min(catalog.warnings.size(),100);out.writeInt(warnings);
            for(int i=0;i<warnings;i++)string(out,catalog.warnings.get(i));
            out.writeInt(-3); // Extended records include provider timestamps.
            out.writeInt(catalog.items.size());
            for(Content c:catalog.items){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("cancelled");
                out.writeByte(c.kind.ordinal());
                string(out,c.id);string(out,c.title);string(out,c.group);string(out,c.image);string(out,c.url);string(out,c.epgId);
                string(out,c.description);string(out,c.year);string(out,c.rating);string(out,c.duration);
                out.writeInt(c.season);out.writeInt(c.episode);out.writeLong(c.added);out.writeInt(c.archiveDays);
            }
        }
        chunks.finish();raw.flush();
    }
    static Snapshot read(InputStream raw,SecretKey key,byte[] binding,int maxEntries)throws Exception{
        DataInputStream header=new DataInputStream(raw);byte[] magic=new byte[MAGIC.length];header.readFully(magic);
        if(!Arrays.equals(magic,MAGIC))throw new IOException("Unknown cache format");
        ChunksIn chunks=new ChunksIn(raw,key,binding);
        Content.Catalog c=new Content.Catalog();
        long stamp;
        try(DataInputStream in=new DataInputStream(new GZIPInputStream(chunks,32768))){
            stamp=in.readLong();if(stamp<0||stamp>System.currentTimeMillis()+86400000L)throw new IOException("Invalid cache timestamp");
            c.epgUrl=string(in);int warnings=in.readInt();if(warnings<0||warnings>100)throw new IOException("Invalid warnings");
            for(int i=0;i<warnings;i++)c.warnings.add(string(in));
            int count=in.readInt();boolean archive=count==-3,extended=archive||count==-2;
            if(extended)count=in.readInt();
            if(count<=0||count>MAX_ENTRIES||count>maxEntries)throw new IOException("Cache exceeds device catalog capacity");
            for(int i=0;i<count;i++){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("cancelled");
                if(i>0&&i%512==0&&M3uParser.memoryTight())throw new IOException("Cache exceeds device memory");
                int kind=in.readUnsignedByte();if(kind>=Content.Kind.values().length)throw new IOException("Invalid kind");
                String id=string(in),title=string(in),group=string(in),art=string(in),url=string(in),epg=string(in);
                String desc=string(in),year=string(in),rating=string(in),duration=string(in);
                c.items.add(new Content(Content.Kind.values()[kind],id,title,group,art,url,epg,desc,year,rating,duration,in.readInt(),in.readInt(),extended?in.readLong():0));
                if(archive)c.items.get(i).archiveDays=in.readInt();
            }
            if(in.read()!=-1)throw new IOException("Trailing catalog data");
            chunks.verifyEnd();
        }
        return new Snapshot(c,stamp);
    }
    static void string(DataOutputStream out,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);if(b.length>MAX_STRING)throw new IOException("Cache field too long");
        out.writeInt(b.length);out.write(b);
    }
    static String string(DataInputStream in)throws IOException{
        int len=in.readInt();if(len<0||len>MAX_STRING)throw new IOException("Invalid cache field");
        byte[] b=new byte[len];in.readFully(b);return new String(b,StandardCharsets.UTF_8);
    }
    private static byte[] aad(byte[] binding,int index,int length){
        byte[] out=new byte[MAGIC.length+binding.length+8];System.arraycopy(MAGIC,0,out,0,MAGIC.length);System.arraycopy(binding,0,out,MAGIC.length,binding.length);
        int p=MAGIC.length+binding.length;
        for(int i=0;i<4;i++){out[p+i]=(byte)(index>>>(24-i*8));out[p+4+i]=(byte)(length>>>(24-i*8));}
        return out;
    }
    static final class ChunksOut extends OutputStream{
        final DataOutputStream raw;final SecretKey key;final byte[] binding;final byte[] buf=new byte[CHUNK];int n,index;boolean finished;
        ChunksOut(OutputStream raw,SecretKey key,byte[] binding){this.raw=new DataOutputStream(raw);this.key=key;this.binding=binding;}
        private void record(int count)throws IOException{
            try{
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key);
                byte[] iv=cipher.getIV();if(iv==null||iv.length!=12)throw new IOException("Invalid nonce");
                cipher.updateAAD(aad(binding,index++,count));byte[] encrypted=cipher.doFinal(buf,0,count);
                raw.writeInt(count);raw.write(iv);raw.write(encrypted);
            }catch(GeneralSecurityException e){throw new IOException("Cache encryption failed",e);}
        }
        @Override public void write(int b)throws IOException{if(finished)throw new IOException("Cache closed");buf[n++]=(byte)b;if(n==CHUNK){record(n);n=0;}}
        @Override public void write(byte[] b,int off,int len)throws IOException{
            if(finished)throw new IOException("Cache closed");
            while(len>0){int k=Math.min(len,CHUNK-n);System.arraycopy(b,off,buf,n,k);n+=k;off+=k;len-=k;if(n==CHUNK){record(n);n=0;}}
        }
        void finish()throws IOException{if(finished)return;if(n>0){record(n);n=0;}record(0);finished=true;raw.flush();}
        @Override public void close()throws IOException{finish();} // leaves the AtomicFile's stream open
    }
    static final class ChunksIn extends InputStream{
        final DataInputStream raw;final SecretKey key;final byte[] binding;byte[] buf=new byte[0];int pos,index;boolean ended;
        ChunksIn(InputStream raw,SecretKey key,byte[] binding){this.raw=new DataInputStream(raw);this.key=key;this.binding=binding;}
        private boolean next()throws IOException{
            if(ended)return false;
            int len=raw.readInt();if(len<0||len>CHUNK)throw new IOException("Invalid cache block");
            byte[] iv=new byte[12],encrypted=new byte[len+16];raw.readFully(iv);raw.readFully(encrypted);
            try{
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));cipher.updateAAD(aad(binding,index++,len));
                buf=cipher.doFinal(encrypted);pos=0;
            }catch(GeneralSecurityException e){throw new IOException("Cache authentication failed",e);}
            if(len==0){ended=true;if(raw.read()!=-1)throw new IOException("Trailing encrypted cache data");return false;}
            return true;
        }
        @Override public int read()throws IOException{if(pos>=buf.length&&!next())return -1;return buf[pos++]&255;}
        @Override public int read(byte[] b,int off,int len)throws IOException{
            if(len==0)return 0;if(pos>=buf.length&&!next())return -1;
            int count=Math.min(len,buf.length-pos);System.arraycopy(buf,pos,b,off,count);pos+=count;return count;
        }
        void verifyEnd()throws IOException{if(read()!=-1)throw new IOException("Unexpected encrypted data");if(!ended)throw new IOException("Missing end marker");}
    }
}
