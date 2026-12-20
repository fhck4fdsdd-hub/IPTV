package at.nightwave.iptv;

import java.util.*;

final class LibraryOrder {
    static final String[] MODES={"Empfohlen","Neu hinzugefügt","Bewertung","Titel A–Z","Titel Z–A","Anbieter"};
    static final String[] LIVE={"Kategorien A–Z","Kategorien Z–A","Meiste Sender","Anbieter"};
    static final String NEW="Neu hinzugefügt",TOP="Top Filme",RATED="Nach Bewertung";
    static final Comparator<Content> RECENT=Comparator.comparingLong((Content c)->c.added).reversed();
    static final Comparator<Content> SCORE=Comparator.comparingDouble((Content c)->c.score).reversed().thenComparing(RECENT);
    static final Comparator<Content> TITLE=Comparator.comparing(c->c.title,String.CASE_INSENSITIVE_ORDER);

    static void sort(List<Content> list,int mode){
        if(mode==1)list.sort(RECENT);
        if(mode==2)list.sort(SCORE);
        if(mode==3)list.sort(TITLE);
        if(mode==4)list.sort(TITLE.reversed());
    }
    static List<String> categories(Map<String,List<Content>> groups,int mode){
        List<String> names=new ArrayList<>(groups.keySet());
        Comparator<String> alpha=Comparator.comparing(s->s.replaceFirst("^[^\\p{L}\\p{N}]+",""),String.CASE_INSENSITIVE_ORDER);
        if(mode==0)names.sort(alpha);
        if(mode==1)names.sort(alpha.reversed());
        if(mode==2)names.sort(Comparator.comparingInt((String s)->groups.get(s).size()).reversed().thenComparing(alpha));
        return names;
    }
    static Map<String,List<Content>> shelves(List<Content> movies,int mode){
        Map<String,List<Content>> result=new LinkedHashMap<>();
        List<Content> rated=new ArrayList<>(),recent=new ArrayList<>();
        for(Content item:movies){
            if(item.score>0)rated.add(item);
            if(item.added>0)recent.add(item);
        }
        sort(recent,1);sort(rated,2);
        if(mode>0 && mode<5)result.put(MODES[mode],movies);
        if(mode!=5){
            if(!recent.isEmpty())result.putIfAbsent(NEW,recent);
            List<Content> top=new ArrayList<>();
            for(Content item:rated){
                if(item.score<7 || top.size()==10)break;
                top.add(item);
            }
            if(!top.isEmpty())result.put(TOP,top);
            if(!rated.isEmpty() && mode!=2)result.put(RATED,rated);
        }
        return result;
    }
}
