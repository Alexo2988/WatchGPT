package de.alilinex.dotsrelay;
import java.net.URI;
final class RelayProtocol {
    static final int RATE=16000,FRAME_BYTES=640,MAX_QUEUE=12;
    static String base(String raw){
        try{
            URI u=URI.create(raw.trim());
            if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||
                u.getRawQuery()!=null||u.getRawFragment()!=null||
                !(u.getRawPath().isEmpty()||"/".equals(u.getRawPath()))||
                (u.getPort()!=-1&&u.getPort()!=443))return "";
            return "https://"+u.getHost()+(u.getPort()==443?":443":"");
        }catch(RuntimeException e){return "";}
    }
    static boolean code(String s){return s!=null&&s.matches("[0-9]{8}");}
    static boolean token(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{43}");}
    private RelayProtocol(){}
}
