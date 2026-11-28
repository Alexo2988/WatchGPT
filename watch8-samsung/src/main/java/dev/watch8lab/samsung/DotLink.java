package dev.watch8lab.samsung;
import java.net.URI;
final class DotLink {
    static final String HOME="https://chatgpt.com/dots";
    static String canonical(String raw){
        try{
            URI u=URI.create(raw.trim());
            if(!"https".equalsIgnoreCase(u.getScheme())||!"chatgpt.com".equalsIgnoreCase(u.getHost())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return "";
            String p=u.getRawPath();
            if(p==null||!p.matches("/dots/[A-Za-z0-9._~-]{1,256}/?"))return "";
            if(p.endsWith("/"))p=p.substring(0,p.length()-1);
            if(p.endsWith("/.")||p.endsWith("/.."))return "";
            return "https://chatgpt.com"+p;
        }catch(RuntimeException e){return "";}
    }
    private DotLink(){}
}
