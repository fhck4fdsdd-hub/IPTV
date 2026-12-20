package at.nightwave.iptv;
import android.graphics.Bitmap;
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
    private static final Map<String,List<ImageView>> pending=new HashMap<>();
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
        v.setImageDrawable(null);
        List<ImageView> waiting=pending.get(key);
        if(waiting!=null){if(!waiting.contains(v))waiting.add(v);return;}
        waiting=new ArrayList<>();waiting.add(v);pending.put(key,waiting);
        worker.execute(()->{
            Bitmap img=null;
            try{img=decode(Network.bytes(url,8*1024*1024),w,h);}catch(Exception|OutOfMemoryError ignored){}
            final Bitmap result=img;
            ui.post(()->{
                List<ImageView> views=pending.remove(key);
                if(result==null||views==null)return;
                cache.put(key,result);
                for(ImageView iv:views)if(url.equals(iv.getTag())){
                    iv.setImageBitmap(result);iv.setAlpha(0f);iv.animate().alpha(1f).setDuration(160).start();
                }
            });
        });
    }
    // Decode close to the displayed size (covering w x h) instead of up to twice the size.
    static Bitmap decode(byte[] b,int w,int h){
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(b,0,b.length,o);
        if(o.outWidth<=0||o.outHeight<=0)return null;
        int sample=1;
        while(o.outWidth/(sample*2)>=w&&o.outHeight/(sample*2)>=h)sample*=2;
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
