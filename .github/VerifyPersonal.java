import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;
import java.util.HexFormat;
public final class VerifyPersonal {
    public static void main(String[] args) throws Exception {
        var result = new ApkVerifier.Builder(new File(args[0])).setMinCheckedPlatformVersion(26).build().verify();
        if (!result.isVerified() || !result.isVerifiedUsingV2Scheme() || result.getSignerCertificates().size() != 1)
            throw new IllegalStateException("APK verification failed " + result.getErrors());
        String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(result.getSignerCertificates().get(0).getEncoded()));
        if (!actual.equals(args[1])) throw new IllegalStateException("Wrong signer");
        System.out.println("Android apksig verified v2 and signer " + actual);
    }
}
