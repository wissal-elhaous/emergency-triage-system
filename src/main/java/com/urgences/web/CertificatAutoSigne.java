package com.urgences.web;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Certificat TLS auto-signé pour servir l'interface en HTTPS sur le réseau du service.
 *
 * <p>Au premier lancement, le certificat est créé avec l'outil {@code keytool} fourni avec Java
 * (dans le même dossier que la commande {@code java}). Il couvre localhost et les adresses des postes
 * (127.0.0.1 à 127.0.0.9). Comme il n'est signé par aucune autorité reconnue, le navigateur affiche un
 * avertissement à la première visite de chaque adresse : il suffit de l'accepter une fois.
 * Les échanges sont ensuite chiffrés.</p>
 */
public final class CertificatAutoSigne {

    /** Le fichier ne contient qu'une clé de test locale ; ce mot de passe protège seulement son format. */
    static final char[] MOT_DE_PASSE = "urgences-tls".toCharArray();

    private CertificatAutoSigne() { }

    /** Charge le certificat, après l'avoir créé s'il n'existe pas encore. */
    public static SSLContext contexte(Path fichier) throws IOException, GeneralSecurityException {
        if (!Files.exists(fichier)) {
            creer(fichier);
        }
        KeyStore magasin = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(fichier)) {
            magasin.load(in, MOT_DE_PASSE);
        }
        KeyManagerFactory cles = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        cles.init(magasin, MOT_DE_PASSE);
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(cles.getKeyManagers(), null, null);
        return ssl;
    }

    private static void creer(Path fichier) throws IOException {
        if (fichier.toAbsolutePath().getParent() != null) {
            Files.createDirectories(fichier.toAbsolutePath().getParent());
        }
        String windows = System.getProperty("os.name", "").toLowerCase().contains("win") ? ".exe" : "";
        Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool" + windows);
        String mdp = new String(MOT_DE_PASSE);
        List<String> commande = List.of(keytool.toString(), "-genkeypair", "-noprompt",
                "-alias", "urgences", "-keyalg", "RSA", "-keysize", "2048", "-validity", "825",
                "-dname", "CN=localhost, OU=Urgences, O=ESM6ISS, C=MA",
                "-ext", "SAN=dns:localhost,ip:127.0.0.1,ip:127.0.0.2,ip:127.0.0.3,ip:127.0.0.4,ip:127.0.0.5,ip:127.0.0.6,ip:127.0.0.7,ip:127.0.0.8,ip:127.0.0.9",
                "-storetype", "PKCS12", "-keystore", fichier.toString(),
                "-storepass", mdp, "-keypass", mdp);
        Process p = new ProcessBuilder(commande).redirectErrorStream(true).start();
        String sortie = new String(p.getInputStream().readAllBytes());
        try {
            if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) {
                throw new IOException("Création du certificat impossible avec " + keytool + " : " + sortie.strip());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Création du certificat interrompue", e);
        }
    }
}
