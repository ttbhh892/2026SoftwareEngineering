package com.campus.animal.rescue.infrastructure;
import com.campus.animal.support.web.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
/** Versioned authenticated encryption for location/contact. Key stays outside the database. */
@Component
public class RescuePrivateFields {
    private final byte[] key; private final SecureRandom random=new SecureRandom();
    public RescuePrivateFields(@Value("${RESCUE_PRIVATE_KEY:}") String encoded) {
        key=encoded.isBlank() ? null : Base64.getDecoder().decode(encoded);
        if(key!=null && key.length!=32) throw new IllegalArgumentException("RESCUE_PRIVATE_KEY must encode 32 bytes");
    }
    public String seal(String value,long clueId) { return transform(value,clueId,true); }
    public String open(String value,long clueId) { return transform(value,clueId,false); }
    private String transform(String value,long clueId,boolean encrypt) {
        if(value==null) return null;
        if(key==null) throw new BusinessException("PRIVATE_STORAGE_UNAVAILABLE","私密信息存储尚未配置",HttpStatus.SERVICE_UNAVAILABLE);
        try {
            byte[] nonce=new byte[12]; byte[] data;
            if(encrypt) { random.nextBytes(nonce); data=value.getBytes(StandardCharsets.UTF_8); }
            else { var parts=value.split(":"); if(parts.length!=3 || !parts[0].equals("v1")) throw new IllegalArgumentException(); nonce=Base64.getDecoder().decode(parts[1]); data=Base64.getDecoder().decode(parts[2]); }
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(("rescue-clue:"+clueId).getBytes(StandardCharsets.UTF_8));
            byte[] result=cipher.doFinal(data);
            return encrypt ? "v1:"+Base64.getEncoder().encodeToString(nonce)+":"+Base64.getEncoder().encodeToString(result) : new String(result,StandardCharsets.UTF_8);
        } catch(Exception e) { throw new IllegalStateException("Cannot process rescue private fields",e); }
    }
}
