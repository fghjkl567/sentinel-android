import com.google.crypto.tink.proto.*;
// Exercise the same metadata readers as the Android release task without signing artifacts.
public class CheckTinkProto {
    public static void main(String[] args) throws Exception {
        byte[] empty = {};
        KeyData.parseFrom(empty);
        Keyset.Key.parseFrom(empty);
        Keyset.parseFrom(empty);
        EciesHkdfKemParams.parseFrom(empty);
        KeyTemplate.parseFrom(empty);
        EciesAeadDemParams.parseFrom(empty);
        EciesAeadHkdfParams.parseFrom(empty);
        EciesAeadHkdfPublicKey.parseFrom(empty);
        AesGcmKeyFormat.parseFrom(empty);
        System.out.println("OK: 9 generated parsers");
    }
}
