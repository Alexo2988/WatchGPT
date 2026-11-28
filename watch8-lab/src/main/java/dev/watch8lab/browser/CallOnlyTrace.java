package dev.watch8lab.browser;
import java.util.LinkedHashMap;
import java.util.Locale;
final class CallOnlyTrace {
    private final LinkedHashMap<String,Long> points=new LinkedHashMap<>();
    private long start=-1,tap=-1;
    private String mode="";
    void begin(long now){points.clear();start=now;tap=-1;mode="";}
    void ensure(long now){if(start<0||tap>=0)begin(now);}
    void call(long now,String mode){ensure(now);tap=now;this.mode=mode;}
    void mark(String name,long now){if(start<0)begin(now);points.putIfAbsent(name,now);}
    private String delta(long now,long origin){return origin<0?"—":now<origin?"vorher":String.format(Locale.GERMANY,"%.2f s",(now-origin)/1000d);}
    String summary(){
        if(start<0)return "Noch kein Start gemessen";
        StringBuilder b=new StringBuilder("Start: "+(mode.isEmpty()?"Vorbereitung":mode)+"\nZeit ab Start / Anruf");
        for(java.util.Map.Entry<String,Long> e:points.entrySet())
            b.append("\n").append(e.getKey()).append(": ").append(delta(e.getValue(),start)).append(" / ").append(delta(e.getValue(),tap));
        return b.toString();
    }
}
