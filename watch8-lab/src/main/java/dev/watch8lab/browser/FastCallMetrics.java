package dev.watch8lab.browser;

import java.util.Locale;

/** Local monotonic intervals; no user content, URL, credentials or audio. */
final class FastCallMetrics {
    private long start,service,ready,command,open,signal;
    private String mode="",signalKind="";
    void begin(long now,String mode){
        start=now;this.mode=mode;service=ready=command=open=signal=0;signalKind="";
    }
    void markService(long now){if(start>0&&service==0)service=now;}
    void markReady(long now){if(start>0&&ready==0)ready=now;}
    void markCommand(long now){if(start>0&&command==0)command=now;}
    void markOpen(long now){if(start>0&&open==0)open=now;}
    void markSignal(long now,String kind){if(start>0&&signal==0){signal=now;signalKind=kind;}}
    static String duration(long ms){return String.format(Locale.GERMANY,"%.2f s",Math.max(0,ms)/1000.0);}
    private String elapsed(long event){return event==0?"—":duration(event-start);}
    String summary(){
        if(start==0)return "Noch kein Anruf gemessen";
        return "Letzter Anruf ("+mode+")\nDienst: "+elapsed(service)+"\nSeite bereit: "+elapsed(ready)
            +"\nAnrufbefehl: "+elapsed(command)+"\nAnruf sichtbar: "+elapsed(open)
            +"\nVerbindungssignal"+(signalKind.isEmpty()?"":" ("+signalKind+")")+": "+elapsed(signal);
    }
}
