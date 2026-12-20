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
    CatalogCache(Context context){file=new AtomicFile(new File(context.getNoBackupFilesDir(),"nightwave-catalog-v1.bin"));}
    private SecretKey key()throws Exception{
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
    void clear(){synchronized(LOCK){file.delete();}}
}
