package org.jeecg.common.util.encryption;


import lombok.Data;

/**
 * @Description: EncryptedString
 * @author: jeecg-boot
 */
@Data
public class  EncryptedString {

    /**
     * 长度为16个字符
     */
    public static  String key = java.util.UUID.randomUUID().toString().replace("-", "").substring(0,16);

    /**
     * 长度为16个字符
     */
    public static  String iv  = java.util.UUID.randomUUID().toString().replace("-", "").substring(0,16);
}
