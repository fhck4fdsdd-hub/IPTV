package at.nightwave.iptv;

import androidx.media3.common.Metadata;
import androidx.media3.extractor.metadata.id3.*;
import org.json.JSONObject;
import java.util.Locale;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class EpisodeMarks {
    long credits,from,to;

    // Optional provider extensions. Accept only explicit units or second-based positions.
    private static long at(JSONObject info,String key){
        double value=info.optDouble(key+"_ms",0);
        if(value<=0)value=info.optDouble(key,0)*1000;
        return value>0 && value<86400000?(long)value:0;
    }
    static void read(Content item,JSONObject info){
        if(info==null)return;
        long runtime=at(info,"duration_secs");
        if(runtime>0)item.providerDurationMs=runtime;
        long credits=at(info,"credits_start");
        if(credits==0)credits=at(info,"outro_start");
        if(credits>0)item.creditsMs=credits;
        long start=at(info,"intro_start"),end=at(info,"intro_end");
        if(end>start){item.openingMs=start;item.openingEndMs=end;}
    }
    void inspect(Metadata data){
        if(data==null)return;
        for(int n=0;n<data.length();n++){
            if(!(data.get(n) instanceof ChapterFrame))continue;
            ChapterFrame chapter=(ChapterFrame)data.get(n);
            String name=chapter.chapterId;
            for(int i=0;i<chapter.getSubFrameCount();i++){
                Id3Frame sub=chapter.getSubFrame(i);
                if(sub instanceof TextInformationFrame && "TIT2".equals(sub.id))name=((TextInformationFrame)sub).value;
            }
            if(name==null)continue;
            String title=name.toLowerCase(Locale.ROOT).trim();
            if(title.matches("(end credits|closing credits|credits|abspann|outro)(\\b.*)?") && chapter.startTimeMs>0)
                credits=chapter.startTimeMs;
            if(title.matches("(intro|opening|opening credits|vorspann)(\\b.*)?") &&
                chapter.startTimeMs>=0 && chapter.endTimeMs>chapter.startTimeMs){
                from=chapter.startTimeMs;to=chapter.endTimeMs;
            }
        }
    }
    static long durationMs(String value){
        if(value==null || !value.matches("[0-9]{1,3}:[0-5][0-9](:[0-5][0-9])?"))return 0;
        long seconds=0;
        for(String part:value.split(":"))seconds=seconds*60+Long.parseLong(part);
        return seconds<86400?seconds*1000:0;
    }
    static long offerAt(long duration,long credits,long learned){
        if(duration<=0)return Long.MAX_VALUE;
        long earliest=duration-duration/4;
        long latest=duration-Math.min(30000,duration/5);
        if(credits>=earliest && credits<duration)return Math.min(latest,Math.max(earliest,credits-3000));
        if(learned>0 && learned<=duration/4)return Math.min(latest,Math.max(earliest,duration-learned-3000));
        return Math.max(earliest,Math.min(latest,duration-Math.min(90000,Math.max(10000,duration/20))));
    }
}
