import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 给更新清单签名。
 * 用法：java -cp "lib/*" tools/SignManifest.java update.json [privateKeyFile]
 * 私钥默认 %USERPROFILE%\.acl-update-signing.pk8（Base64 PKCS#8）。
 */
public final class SignManifest {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("用法: SignManifest <manifest.json> [privateKeyFile]");
            System.exit(2);
        }
        Path manifest = Path.of(args[0]);
        Path keyFile = args.length > 1 ? Path.of(args[1])
                : Path.of(System.getProperty("user.home"), ".acl-update-signing.pk8");
        byte[] keyBytes = Base64.getDecoder().decode(Files.readString(keyFile).trim());
        PrivateKey key = KeyFactory.getInstance("Ed25519")
                .generatePrivate(new PKCS8EncodedKeySpec(keyBytes));

        JsonObject json = JsonParser.parseString(
                Files.readString(manifest, StandardCharsets.UTF_8)).getAsJsonObject();
        String version = json.get("version").getAsString();
        String jar = json.get("jar").getAsString();
        String sha256 = json.has("jarsha256") ? json.get("jarsha256").getAsString() : "";
        String sha1 = json.has("jarsha1") ? json.get("jarsha1").getAsString() : "";
        String digest = sha256.isBlank() ? sha1 : sha256;
        boolean force = json.has("force") && json.get("force").getAsBoolean();
        String notes = json.has("notes") ? json.get("notes").getAsString() : "";
        List<String> mirrors = new ArrayList<>();
        if (json.has("mirrors") && json.get("mirrors").isJsonArray()) {
            JsonArray array = json.getAsJsonArray("mirrors");
            for (var el : array) {
                mirrors.add(el.getAsString());
            }
        }
        StringBuilder canonicalBuilder = new StringBuilder();
        for (String field : new String[]{version, jar, digest, String.valueOf(force),
                notes, String.join(",", mirrors)}) {
            canonicalBuilder.append(field.length()).append(':').append(field).append('\n');
        }
        String canonical = canonicalBuilder.toString();
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(key);
        signer.update(canonical.getBytes(StandardCharsets.UTF_8));
        json.addProperty("sig", Base64.getEncoder().encodeToString(signer.sign()));
        Files.writeString(manifest, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json)
                + "\n", StandardCharsets.UTF_8);
        System.out.println("signed " + manifest + " version=" + version);
    }
}
