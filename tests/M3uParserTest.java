package at.nightwave.iptv;
import java.io.StringReader;

public final class M3uParserTest {
    private static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        String m3u="\uFEFF#EXTM3U x-tvg-url=\"https://example.test/guide.xml\"\n"+
            "#EXTINF:-1 tvg-id=\"demo.one\" tvg-logo=\"https://example.test/logo.png\" group-title=\"Nachrichten, Welt\",Kanal 1\n"+
            "https://example.test/live/one.ts\n"+
            "#EXTINF:-1 group-title='Filme',Mein Film\nhttps://example.test/movie/a.mp4\n"+
            "#EXTINF:-1 group-title=\"Serien\",Meine Serie S02E03\nhttps://example.test/series/s2e3.mkv\n"+
            "#EXTINF:-1,Relativer Sender\n#EXTGRP:Lokale Sender\nrelative.m3u8\n"+
            "#EXTINF:-1,Duplikat\nhttps://example.test/live/one.ts\n"+
            "#EXTINF:-1,Ungültig\nfile:///etc/passwd\n";
        Content.Catalog c=M3uParser.parse(new StringReader(m3u),"https://example.test/playlist.m3u");
        check(c.items.size()==4,"4 unique HTTP entries");
        check(c.epgUrl.equals("https://example.test/guide.xml"),"XMLTV URL");
        check(c.items.get(0).kind==Content.Kind.LIVE,"live");
        check(c.items.get(0).group.equals("Nachrichten, Welt"),"quoted comma");
        check(c.items.get(0).epgId.equals("demo.one"),"EPG ID");
        check(c.items.get(1).kind==Content.Kind.MOVIE,"movie");
        check(c.items.get(2).kind==Content.Kind.EPISODE,"episode");
        check(c.items.get(2).season==2&&c.items.get(2).episode==3,"season episode number");
        check(M3uParser.seriesName(c.items.get(2)).equals("Meine Serie"),"series name");
        check(c.items.get(3).url.equals("https://example.test/relative.m3u8"),"relative stream");
        check(c.items.get(3).group.equals("Lokale Sender"),"EXTGRP");
        check(!Network.webUrl("file:///etc/passwd"),"disallow local file stream");
        check(Network.webUrl("https://example.test:8443/path"),"valid HTTPS");
        check(Network.segment("a b/c").equals("a%20b%2Fc"),"escaped credential path");
        System.out.println("PASS: 14 parser/network tests");
    }
}
