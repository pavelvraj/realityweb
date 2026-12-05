package cz.realityweb.app.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

@Component
public class RuntimeConfigurationVault {
    private static final byte[] MAGIC = "RWCFG01".getBytes(StandardCharsets.US_ASCII);
    private static final int NONCE_LENGTH = 12;

    private final Path dataDirectory;
    private final Path keyFile;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public RuntimeConfigurationVault(
            @Value("${realityweb.data-dir:}") String configuredDataDirectory,
            @Value("${realityweb.encryption-key-file:}") String configuredKeyFile,
            ObjectMapper objectMapper) {
        String dataPath = configuredDataDirectory == null ? "" : configuredDataDirectory.trim();
        if (dataPath.isEmpty()) {
            String programData = System.getenv("ProgramData");
            dataPath = programData == null || programData.isBlank()
                    ? Path.of(System.getProperty("user.home"), ".realityweb", "data").toString()
                    : Path.of(programData, "RealityWeb").toString();
        }
        dataDirectory = Path.of(dataPath).toAbsolutePath().normalize();
        keyFile = configuredKeyFile == null || configuredKeyFile.isBlank()
                ? null : Path.of(configuredKeyFile).toAbsolutePath().normalize();
        this.objectMapper = objectMapper;
    }

    public boolean isConfigured() {
        return Files.isRegularFile(configurationFile());
    }

    public Optional<RuntimeConfiguration> read() {
        if (!isConfigured()) return Optional.empty();
        try {
            byte[] encrypted = Files.readAllBytes(configurationFile());
            if (encrypted.length < MAGIC.length + NONCE_LENGTH + 16) {
                throw new IllegalStateException("Runtime configuration is incomplete.");
            }
            for (int i = 0; i < MAGIC.length; i++) {
                if (encrypted[i] != MAGIC[i]) throw new IllegalStateException("Runtime configuration format is unknown.");
            }
            byte[] nonce = new byte[NONCE_LENGTH];
            System.arraycopy(encrypted, MAGIC.length, nonce, 0, nonce.length);
            byte[] cipherText = new byte[encrypted.length - MAGIC.length - nonce.length];
            System.arraycopy(encrypted, MAGIC.length + nonce.length, cipherText, 0, cipherText.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, loadKey(), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(MAGIC);
            return Optional.of(objectMapper.readValue(cipher.doFinal(cipherText), RuntimeConfiguration.class));
        } catch (Exception exception) {
            throw new IllegalStateException("The encrypted RealityWeb configuration cannot be read.", exception);
        }
    }

    public void write(RuntimeConfiguration configuration) {
        try {
            Files.createDirectories(dataDirectory);
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, loadKey(), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(MAGIC);
            byte[] cipherText = cipher.doFinal(objectMapper.writeValueAsBytes(configuration));
            byte[] output = new byte[MAGIC.length + nonce.length + cipherText.length];
            System.arraycopy(MAGIC, 0, output, 0, MAGIC.length);
            System.arraycopy(nonce, 0, output, MAGIC.length, nonce.length);
            System.arraycopy(cipherText, 0, output, MAGIC.length + nonce.length, cipherText.length);
            Path temporary = dataDirectory.resolve("configuration.bin.tmp");
            Files.write(temporary, output);
            setOwnerOnly(temporary);
            try {
                Files.move(temporary, configurationFile(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, configurationFile(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            setOwnerOnly(configurationFile());
        } catch (Exception exception) {
            throw new IllegalStateException("The encrypted RealityWeb configuration could not be saved.", exception);
        }
    }

    public String encryptText(String value) {
        if (value == null || value.isBlank()) return "";
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, loadKey(), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(MAGIC);
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] encoded = new byte[nonce.length + encrypted.length];
            System.arraycopy(nonce, 0, encoded, 0, nonce.length);
            System.arraycopy(encrypted, 0, encoded, nonce.length, encrypted.length);
            return Base64.getEncoder().encodeToString(encoded);
        } catch (Exception exception) {
            throw new IllegalStateException("The value could not be encrypted.", exception);
        }
    }

    public String decryptText(String value) {
        if (value == null || value.isBlank()) return "";
        try {
            byte[] encoded = Base64.getDecoder().decode(value);
            byte[] nonce = new byte[NONCE_LENGTH];
            System.arraycopy(encoded, 0, nonce, 0, nonce.length);
            byte[] cipherText = new byte[encoded.length - nonce.length];
            System.arraycopy(encoded, nonce.length, cipherText, 0, cipherText.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, loadKey(), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(MAGIC);
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            throw new IllegalStateException("The encrypted value cannot be read.", exception);
        }
    }

    private javax.crypto.SecretKey loadKey() throws Exception {
        if (keyFile == null || !Files.isRegularFile(keyFile)) {
            throw new IllegalStateException("Runtime encryption key is missing. Run scripts/initialize-runtime.ps1 or configure REALITYWEB_ENCRYPTION_KEY_FILE.");
        }
        byte[] key = Base64.getDecoder().decode(Files.readString(keyFile, StandardCharsets.US_ASCII).trim());
        if (key.length != 32) throw new IllegalStateException("Runtime encryption key must decode to 32 bytes.");
        return new SecretKeySpec(key, "AES");
    }

    private Path configurationFile() {
        return dataDirectory.resolve("configuration.bin");
    }

    private void setOwnerOnly(Path path) {
        try {
            Files.setPosixFilePermissions(path, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | java.io.IOException ignored) {
            // Windows runtime folders are secured by initialize-runtime.ps1 ACLs.
        }
    }
}
