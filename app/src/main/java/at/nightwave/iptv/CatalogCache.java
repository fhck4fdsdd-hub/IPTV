package at.nightwave.iptv;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.security.KeyStore;
import javax.crypto.*;

// Android app-private storage (not an imported database and not a server-side cache).
final class CatalogCache {
    private static final String ALIAS="NightWaveCatalogKeyV1";
    private static final Object LOCK=new Object();
    private final AtomicFile file;
    CatalogCache(Context context){file=new AtomicFile(new File(context.getNoBackupFilesDir(),Store.slot(context)+"-catalog-v1.bin"));}
    private static synchronized SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return kg.generateKey();
    }
    private byte[] binding(Provider p)throws Exception{return CatalogCodec.binding(p.type.name(),p.address,p.username,p.password);}
    CatalogCodec.Snapshot load(Provider provider)throws Exception{synchronized(LOCK){
        try(InputStream in=new BufferedInputStream(file.openRead(),65536)){
            return CatalogCodec.read(in,key(),binding(provider),M3uParser.deviceEntryLimit());
        }catch(FileNotFoundException e){return null;}
    }}
    void save(Provider provider,Content.Catalog catalog,long timestamp)throws Exception{synchronized(LOCK){
        FileOutputStream out=file.startWrite();
        try{
            BufferedOutputStream buffered=new BufferedOutputStream(out,65536);
            CatalogCodec.write(buffered,key(),binding(provider),catalog,timestamp);
            buffered.flush();file.finishWrite(out);
        }catch(Exception e){file.failWrite(out);throw e;}
    }}
    private AtomicFile guideFile(){return new AtomicFile(new File(file.getBaseFile()+".guide"));}
    private byte[] epgBinding(String url)throws Exception{return CatalogCodec.binding("guide1",url,"","");}
    Guide readGuide(String url,long now){
        synchronized(LOCK){
            try(InputStream raw=new BufferedInputStream(guideFile().openRead())){
                CatalogCodec.ChunksIn chunks=new CatalogCodec.ChunksIn(raw,key(),epgBinding(url));
                try(DataInputStream in=new DataInputStream(new java.util.zip.GZIPInputStream(chunks,32768))){
                    Guide guide=Guide.read(in,now);chunks.verifyEnd();return guide;
                }
            }catch(Exception missing){return null;}
        }
    }
    private boolean removed;
    void saveGuide(String url,Guide guide){
        synchronized(LOCK){
            if(removed)return;
            AtomicFile dest=guideFile();FileOutputStream stream=null;
            try{
                stream=dest.startWrite();
                CatalogCodec.ChunksOut chunks=new CatalogCodec.ChunksOut(stream,key(),epgBinding(url));
                try(DataOutputStream out=new DataOutputStream(new java.util.zip.GZIPOutputStream(chunks,32768))){
                    guide.write(out);
                }
                dest.finishWrite(stream);
            }catch(Exception failure){if(stream!=null)dest.failWrite(stream);}
        }
    }
    void clear(){synchronized(LOCK){removed=true;file.delete();guideFile().delete();}}
}
