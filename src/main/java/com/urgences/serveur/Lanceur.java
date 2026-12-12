package com.urgences.serveur;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fenêtre de l'application : un double-clic sur urgences.jar (ou sur l'icône du Bureau)
 * démarre le serveur et affiche un bouton par poste. Fermer la fenêtre arrête le serveur.
 *
 * <p>Avec des arguments (scripts .bat), on garde le fonctionnement en console de
 * {@link ServeurMain}.</p>
 */
public final class Lanceur {

    static final int PORT_TCP = 5151;
    static final int PORT_WEB = 8095;

    private static final Color ENCRE = new Color(0x12161f);
    private static final Color ROUGE = new Color(0xc8102e);
    private static final Color FOND = new Color(0xf5f6f8);
    private static final Color GRIS = new Color(0x5b6270);

    /** Un poste de la base de démonstration : son adresse, son compte et son libellé. */
    record Poste(String groupe, String hote, String chemin, String compte, String libelle) {
        String url() {
            return "http://" + hote + ":" + PORT_WEB + chemin;
        }
    }

    static final List<Poste> POSTES = List.of(
            new Poste("Administration", "localhost", "/", "admin / Admin2026", "Administration"),
            new Poste("Accueil administratif", "127.0.0.1", "/", "accueil / Accueil123", "Leila IDRISSI"),
            new Poste("Accueil administratif", "127.0.0.2", "/", "accueil2 / Accueil456", "Hamza BENJELLOUN"),
            new Poste("Infirmiers d'accueil", "127.0.0.3", "/", "ioa / Infirmiere1", "Sophie MARTIN"),
            new Poste("Infirmiers d'accueil", "127.0.0.4", "/", "ioa2 / Infirmier2", "Youssef ALAMI"),
            new Poste("Infirmiers d'accueil", "127.0.0.5", "/", "ioa3 / Infirmiere3", "Nadia CHAOUI"),
            new Poste("Médecins", "127.0.0.6", "/", "doc / Medecin123", "Dr BENALI, médecine"),
            new Poste("Médecins", "127.0.0.7", "/", "doc2 / Medecin456", "Dr EL FASSI, trauma"),
            new Poste("Médecins", "127.0.0.8", "/", "doc3 / Medecin789", "Dr NAJI, pédiatrie"),
            new Poste("Médecins", "127.0.0.9", "/", "doc4 / Medecin321", "Dr TAHIRI, polyvalent"),
            new Poste("Salle d'attente", "localhost", "/affichage", "sans connexion", "Écran de la salle"));

    private Lanceur() { }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            ServeurMain.main(args);                     // scripts .bat : mode console inchangé
            return;
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignore) {
            // apparence par défaut
        }
        JTextArea journal = new JTextArea(8, 60);
        rediriger(journal);

        if (serveurDejaOuvert()) {
            ouvrir(POSTES.get(0).url());
            JOptionPane.showMessageDialog(null, "L'application Urgences est déjà ouverte.\n"
                    + "Utilisez sa fenêtre pour ouvrir les postes.", "Urgences", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        Path base;
        try {
            base = preparerDonnees();
            ServeurMain.demarrer(new String[] {String.valueOf(PORT_TCP), base.toString(), String.valueOf(PORT_WEB)});
        } catch (java.net.BindException e) {
            erreur("Le port " + PORT_WEB + " est déjà utilisé par un autre programme.\n"
                    + "Fermez les fenêtres noires du serveur (demarrer-propre.bat) puis relancez.");
            return;
        } catch (Exception e) {
            erreur("Le serveur n'a pas pu démarrer :\n" + e.getMessage());
            return;
        }
        Path dossier = base.getParent();
        SwingUtilities.invokeLater(() -> fenetre(journal, dossier).setVisible(true));
    }

    /**
     * Même règle que les scripts : données dans %USERPROFILE%\Urgences-donnees, base de
     * démonstration au premier lancement, et une base d'une version précédente mise de côté.
     */
    static Path preparerDonnees() throws IOException {
        Path dossier = Path.of(System.getProperty("user.home"), "Urgences-donnees");
        Files.createDirectories(dossier);
        Path base = dossier.resolve("urgences.db");
        Path marque = dossier.resolve("base-demo.txt");
        if (Files.exists(base) && !Files.exists(marque)) {
            Files.move(base, dossier.resolve("urgences-ancienne.db"), StandardCopyOption.REPLACE_EXISTING);
            Path wal = dossier.resolve("urgences.db-wal");
            if (Files.exists(wal)) {
                Files.move(wal, dossier.resolve("urgences-ancienne.db-wal"), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.deleteIfExists(dossier.resolve("urgences.db-shm"));
            System.out.println("Ancienne base mise de côté : urgences-ancienne.db");
        }
        if (!Files.exists(base)) {
            System.setProperty("URGENCES_ADMIN_MDP", "Admin2026");
            System.setProperty("URGENCES_DONNEES_DEMO", "1");
            Files.writeString(marque, "demo");
        }
        return base;
    }

    private static boolean serveurDejaOuvert() {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", PORT_WEB), 300);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static JFrame fenetre(JTextArea journal, Path dossier) {
        JFrame f = new JFrame("Urgences");
        f.setIconImage(icone(64));
        f.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        f.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                quitter(f);
            }
        });

        JPanel entete = new JPanel(new BorderLayout(12, 0));
        entete.setBackground(ENCRE);
        entete.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        JLabel titre = new JLabel("Urgences", new javax.swing.ImageIcon(icone(26)), JLabel.LEFT);
        titre.setIconTextGap(10);
        titre.setForeground(Color.WHITE);
        titre.setFont(titre.getFont().deriveFont(Font.BOLD, 22f));
        JLabel etat = new JLabel("●  Serveur en marche");
        etat.setForeground(new Color(0x7fd99a));
        etat.setFont(etat.getFont().deriveFont(Font.BOLD, 13f));
        entete.add(titre, BorderLayout.WEST);
        entete.add(etat, BorderLayout.EAST);

        JPanel corps = new JPanel();
        corps.setLayout(new BoxLayout(corps, BoxLayout.Y_AXIS));
        corps.setBackground(FOND);
        corps.setBorder(BorderFactory.createEmptyBorder(14, 18, 10, 18));
        corps.add(texte("Cliquez sur un poste : il s'ouvre dans le navigateur, l'identifiant déjà rempli.", GRIS));
        corps.add(Box.createVerticalStrut(8));

        String groupe = null;
        JPanel grille = null;
        for (Poste p : POSTES) {
            if (!p.groupe().equals(groupe)) {
                groupe = p.groupe();
                JLabel g = texte(groupe, ENCRE);
                g.setFont(g.getFont().deriveFont(Font.BOLD, 13f));
                g.setBorder(BorderFactory.createEmptyBorder(10, 0, 4, 0));
                corps.add(g);
                grille = new JPanel(new GridLayout(0, 3, 8, 8));
                grille.setOpaque(false);
                grille.setAlignmentX(JComponent.LEFT_ALIGNMENT);
                corps.add(grille);
            }
            grille.add(bouton(p));
        }

        List<String> reseau = adressesReseau();
        corps.add(Box.createVerticalStrut(14));
        corps.add(texte(reseau.isEmpty()
                ? "Autres appareils : connectez ce PC à un réseau Wi-Fi pour y accéder depuis un autre appareil."
                : "Depuis un autre PC ou un téléphone sur le même Wi-Fi : " + String.join("   ou   ", reseau), ENCRE));
        corps.add(texte("Données enregistrées dans : " + dossier, GRIS));

        journal.setEditable(false);
        journal.setLineWrap(true);
        journal.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        JScrollPane defile = new JScrollPane(journal);
        defile.setBorder(BorderFactory.createTitledBorder("Messages du serveur"));
        defile.setPreferredSize(new Dimension(600, 110));
        defile.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        corps.add(Box.createVerticalStrut(10));
        corps.add(defile);

        JPanel pied = new JPanel(new BorderLayout());
        pied.setBackground(FOND);
        pied.setBorder(BorderFactory.createEmptyBorder(6, 18, 14, 18));
        pied.add(texte("Fermer cette fenêtre arrête l'application.", GRIS), BorderLayout.WEST);
        JButton arreter = new JButton("Arrêter et quitter");
        arreter.addActionListener(e -> quitter(f));
        pied.add(arreter, BorderLayout.EAST);

        f.getContentPane().setBackground(FOND);
        f.add(entete, BorderLayout.NORTH);
        f.add(corps, BorderLayout.CENTER);
        f.add(pied, BorderLayout.SOUTH);
        f.pack();
        f.setMinimumSize(f.getSize());
        f.setLocationRelativeTo(null);
        return f;
    }

    private static JButton bouton(Poste p) {
        JButton b = new JButton("<html><b>" + p.libelle() + "</b><br><span style='color:#5b6270'>"
                + p.compte() + "</span></html>");
        b.setHorizontalAlignment(JButton.LEFT);
        b.setToolTipText(p.url());
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> ouvrir(p.url()));
        return b;
    }

    private static JLabel texte(String t, Color c) {
        JLabel l = new JLabel(t);
        l.setForeground(c);
        l.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return l;
    }

    private static void ouvrir(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "Ouvrez cette adresse dans le navigateur :\n" + url,
                    "Urgences", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private static void quitter(JFrame f) {
        int r = JOptionPane.showConfirmDialog(f, "Arrêter l'application ?\nLes postes ouverts seront déconnectés."
                + " Les données restent enregistrées.", "Urgences", JOptionPane.OK_CANCEL_OPTION);
        if (r == JOptionPane.OK_OPTION) {
            System.exit(0);                             // les crochets d'arrêt ferment proprement les serveurs
        }
    }

    private static void erreur(String message) {
        JOptionPane.showMessageDialog(null, message, "Urgences", JOptionPane.ERROR_MESSAGE);
        System.exit(1);
    }

    /** Adresses IPv4 du PC sur le réseau local, pour les autres appareils. */
    static List<String> adressesReseau() {
        List<String> res = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) {
                    continue;
                }
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        res.add("http://" + a.getHostAddress() + ":" + PORT_WEB + "/");
                    }
                }
            }
        } catch (Exception ignore) {
            // pas de réseau
        }
        return res.size() > 2 ? res.subList(0, 2) : res;
    }

    /** Croix rouge sur fond transparent, dessinée en code (pas de fichier image à fournir). */
    static Image icone(int taille) {
        BufferedImage img = new BufferedImage(taille, taille, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(ROUGE);
        int b = Math.round(taille * 0.32f);
        int m = (taille - b) / 2;
        g.fillRoundRect(m, 0, b, taille, b / 3, b / 3);
        g.fillRoundRect(0, m, taille, b, b / 3, b / 3);
        g.dispose();
        return img;
    }

    /** Recopie les messages du serveur dans la fenêtre (et toujours dans la console). */
    private static void rediriger(JTextArea zone) {
        PrintStream console = System.out;
        OutputStream versZone = new OutputStream() {
            private final java.io.ByteArrayOutputStream tampon = new java.io.ByteArrayOutputStream();

            @Override
            public synchronized void write(int c) {
                console.write(c);
                tampon.write(c);
                if (c == '\n') {
                    String ligne = tampon.toString(StandardCharsets.UTF_8);
                    tampon.reset();
                    SwingUtilities.invokeLater(() -> {
                        zone.append(ligne);
                        zone.setCaretPosition(zone.getDocument().getLength());
                    });
                }
            }
        };
        PrintStream double_ = new PrintStream(versZone, true, StandardCharsets.UTF_8);
        System.setOut(double_);
        System.setErr(double_);
        java.util.logging.Logger racine = java.util.logging.Logger.getLogger("");
        for (java.util.logging.Handler h : racine.getHandlers()) {
            racine.removeHandler(h);
        }
        java.util.logging.ConsoleHandler h = new java.util.logging.ConsoleHandler();
        h.setFormatter(new java.util.logging.SimpleFormatter() {
            @Override
            public String format(java.util.logging.LogRecord r) {
                return formatMessage(r) + System.lineSeparator();
            }
        });
        racine.addHandler(h);
    }
}
