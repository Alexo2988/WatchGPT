package de.alilinex.dotsrelay;
import org.junit.Test;
import static org.junit.Assert.*;
public class RelayProtocolTest {
    @Test public void httpsOnly(){
        assertEquals("https://example.com",RelayProtocol.base("https://example.com/"));
        for(String s:new String[]{"http://example.com","https://u:p@example.com","https://example.com/?token=x","https://example.com/#fragment","https://example.com/path","https://example.com:8765"})assertEquals("",RelayProtocol.base(s));
    }
    @Test public void pairing(){assertTrue(RelayProtocol.code("00123456"));assertFalse(RelayProtocol.code("123"));assertTrue(RelayProtocol.token("a".repeat(43)));assertFalse(RelayProtocol.token("a".repeat(44)));}
    @Test public void frame(){assertEquals(RelayProtocol.RATE*2/50,RelayProtocol.FRAME_BYTES);}
}
