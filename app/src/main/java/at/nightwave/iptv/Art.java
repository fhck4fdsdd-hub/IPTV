package at.nightwave.iptv;
import android.graphics.Bitmap;
import java.io.*;
import java.util.Arrays;
import java.util.Comparator;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
final class Art {
    private static final Handler ui=new Handler(Looper.getMainLooper());
    // LIFO queue: the most recently requested (currently visible) images are loaded first.
    private static final ExecutorService worker=new ThreadPoolExecutor(3,3,30,TimeUnit.SECONDS,new LinkedBlockingDeque<Runnable>(){
        @Override public boolean offer(Runnable r){return offerFirst(r);}
    });
    private static final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(cacheBytes()){
        @Override protected int sizeOf(String key,Bitmap b){return b.getByteCount();}
    };
    // Requests already in flight; accessed on the UI thread only.
    private static final Map<String,List<ImageView>> pending=new java.util.concurrent.ConcurrentHashMap<>();
    private Art(){}
    static int cacheBytes(){
        long max=Runtime.getRuntime().maxMemory();
        return (int)Math.max(16L*1024*1024,Math.min(64L*1024*1024,max/6));
    }
    static void load(ImageView v,String url,int maxWidth,int maxHeight){
        v.setTag(url);
        if(!Network.webUrl(url)){v.setImageDrawable(null);return;}
        final int w=Math.max(16,maxWidth),h=Math.max(16,maxHeight);
        final String key=url+"@"+w+"x"+h;
        Bitmap cached=cache.get(key);
        if(cached!=null){v.setAlpha(1f);v.setImageBitmap(cached);return;}
        // Drawing starts only for images that make it onto the screen.
        v.setImageDrawable(new android.graphics.drawable.ColorDrawable(0x00000000){
            boolean started;
            @Override public void draw(android.graphics.Canvas canvas){
                if(started)return;
                started=true;
                v.post(()->{if(v.getDrawable()==this)request(v,url,w,h,key);});
            }
        });
    }
    private static void request(ImageView v,String url,int w,int h,String key){
        Bitmap hit=cache.get(key);
        if(hit!=null){v.setAlpha(1f);v.setImageBitmap(hit);return;}
        List<ImageView> waiting=pending.get(key);
        if(waiting!=null){if(!waiting.contains(v))waiting.add(v);return;}
        waiting=new java.util.concurrent.CopyOnWriteArrayList<>();waiting.add(v);pending.put(key,waiting);
        File dir=new File(v.getContext().getCacheDir(),"art-v1");
        v.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(android.view.View view){}
            public void onViewDetachedFromWindow(android.view.View view){
                view.removeOnAttachStateChangeListener(this);
                List<ImageView> current=pending.get(key);
                if(current!=null)current.remove(v);
                if(url.equals(v.getTag()))load(v,url,w,h);
            }
        });
        worker.execute(()->{
            Bitmap img=null;
            boolean skipped=pending.get(key).isEmpty();
            try{if(!skipped)img=decode(bytes(dir,url),w,h);}catch(Exception|OutOfMemoryError ignored){}
            final Bitmap result=img;
            ui.post(()->{
                List<ImageView> views=pending.remove(key);
                if(views==null)return;
                if(skipped){
                    for(ImageView view:views)if(view.isAttachedToWindow()&&url.equals(view.getTag()))load(view,url,w,h);
                    return;
                }
                if(result==null)return;
                cache.put(key,result);
                for(ImageView iv:views)if(url.equals(iv.getTag())){
                    iv.setImageBitmap(result);iv.setAlpha(0f);iv.animate().alpha(1f).setDuration(100).start();
                }
            });
        });
    }
    private static final long DISK_LIMIT=80L*1024*1024;
    private static final int MAX_BYTES=8*1024*1024;
    private static final Object[] locks=new Object[32];
    static {for(int i=0;i<locks.length;i++)locks[i]=new Object();}
    private static int writes;
    // Keep original compressed bytes so a second size needs no second download.
    static byte[] bytes(File dir,String url)throws Exception{
        byte[] digest=java.security.MessageDigest.getInstance("SHA-256")
            .digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String name=android.util.Base64.encodeToString(digest,android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP);
        synchronized(locks[digest[0]&31]){
            File file=new File(dir,name);
            if(file.isFile() && System.currentTimeMillis()-file.lastModified()<86400000L){
                try(InputStream input=new FileInputStream(file)){
                    byte[] data=Network.read(input,MAX_BYTES);
                    if(data.length>0)return data;
                }catch(IOException evicted){/* Android can clear cache files at any time. */}
            }
            byte[] data=Network.bytes(url,MAX_BYTES);
            BitmapFactory.Options info=new BitmapFactory.Options();info.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(data,0,data.length,info);
            if(info.outWidth>0 && info.outHeight>0 && (dir.isDirectory()||dir.mkdirs())){
                android.util.AtomicFile entry=new android.util.AtomicFile(file);
                FileOutputStream out=null;
                try{
                    out=entry.startWrite();out.write(data);entry.finishWrite(out);
                    trim(dir,data.length);
                }catch(IOException ignored){entry.failWrite(out);}
            }
            return data;
        }
    }
    private static synchronized void trim(File dir,int size){
        if(writes++%16!=0 && size<512*1024)return;
        File[] files=dir.listFiles(f->f.isFile()&&!f.getName().contains("."));
        if(files==null)return;
        long total=0;
        for(File f:files)total+=f.length();
        if(total<=DISK_LIMIT)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        for(File f:files){
            long length=f.length();
            if(f.delete())total-=length;
            if(total<DISK_LIMIT*9/10)break;
        }
    }
    // Decode close to the displayed size (covering w x h) instead of up to twice the size.
    static Bitmap decode(byte[] b,int w,int h){
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(b,0,b.length,o);
        if(o.outWidth<=0||o.outHeight<=0)return null;
        int sample=1;
        while(o.outWidth/(sample*2)>=w&&o.outHeight/(sample*2)>=h)sample*=2;
        while((long)(o.outWidth/sample)*(o.outHeight/sample)>4000000L)sample*=2;
        o.inJustDecodeBounds=false;o.inSampleSize=sample;
        Bitmap img=BitmapFactory.decodeByteArray(b,0,b.length,o);
        if(img==null)return null;
        float scale=Math.max((float)w/img.getWidth(),(float)h/img.getHeight());
        if(scale<0.8f){
            Bitmap scaled=Bitmap.createScaledBitmap(img,Math.max(1,Math.round(img.getWidth()*scale)),Math.max(1,Math.round(img.getHeight()*scale)),true);
            if(scaled!=img)img.recycle();
            img=scaled;
        }
        return img;
    }
}
