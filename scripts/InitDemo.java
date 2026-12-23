import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import org.jeecg.common.util.PasswordUtil;

/** Produces an installation-specific credential file and sends only updates to mysql. */
public final class InitDemo {
    public static void main(String[] args) throws Exception {
        SecureRandom rng = new SecureRandom();
        List<String> credentials = new ArrayList<>();
        List<String> updates = new ArrayList<>();
        for (String user : List.of("admin_01", "company_01", "user_a", "user_b")) {
            byte[] entropy = new byte[12];
            rng.nextBytes(entropy);
            String password = Base64.getUrlEncoder().withoutPadding().encodeToString(entropy) + "!aA7";
            String salt = String.format("%08x", rng.nextInt());
            String encoded = PasswordUtil.encrypt(user, password, salt);
            if (encoded == null || !encoded.matches("[0-9a-fA-F]+")) throw new IllegalStateException();
            credentials.add(user + "\t" + password);
            updates.add("UPDATE sys_user SET salt='" + salt + "', password='" + encoded
                + "' WHERE username='" + user + "' AND password IS NULL;");
        }
        Files.write(Path.of(args[0]), credentials, StandardOpenOption.CREATE_NEW);
        System.out.println("START TRANSACTION;");
        updates.forEach(System.out::println);
        System.out.println("COMMIT;");
    }
}
