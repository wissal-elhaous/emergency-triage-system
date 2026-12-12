package com.urgences.simulation;

import com.urgences.protocole.Protocole;

import java.util.ArrayList;
import java.util.List;

/**
 * Lance une simulation contre un serveur déjà démarré.
 *
 * <pre>
 * mvn compile exec:java -Dexec.mainClass=com.urgences.simulation.SimulationMain \
 *     -Dexec.args="--duree 60 --arrivees 30 --acceleration 60 --infirmier ioa:Infirmiere1 --medecin doc:Medecin123"
 * </pre>
 *
 * Options : --hote (localhost), --port (5050), --duree en secondes réelles (60),
 * --arrivees par heure simulée (12), --acceleration (60), --graine (42),
 * --infirmier login:mdp (obligatoire), --medecin login:mdp (au moins un, répétable).
 */
public final class SimulationMain {

    private SimulationMain() { }

    public static void main(String[] args) throws Exception {
        String hote = "localhost";
        int port = Protocole.PORT_PAR_DEFAUT;
        long duree = 60;
        double arrivees = 12;
        double acceleration = 60;
        long graine = 42;
        Simulation.Compte infirmier = null;
        List<Simulation.Compte> medecins = new ArrayList<>();

        for (int i = 0; i + 1 < args.length; i += 2) {
            String v = args[i + 1];
            switch (args[i]) {
                case "--hote"         -> hote = v;
                case "--port"         -> port = Integer.parseInt(v);
                case "--duree"        -> duree = Long.parseLong(v);
                case "--arrivees"     -> arrivees = Double.parseDouble(v);
                case "--acceleration" -> acceleration = Double.parseDouble(v);
                case "--graine"       -> graine = Long.parseLong(v);
                case "--infirmier"    -> infirmier = compte(v);
                case "--medecin"      -> medecins.add(compte(v));
                default -> throw new IllegalArgumentException("Option inconnue : " + args[i]);
            }
        }
        if (infirmier == null || medecins.isEmpty()) {
            System.err.println("Il faut --infirmier login:mdp et au moins un --medecin login:mdp");
            System.exit(1);
        }

        System.out.printf("Simulation : %.0f arrivées/heure, accélération ×%.0f, %d médecin(s), %d s...%n",
                arrivees, acceleration, medecins.size(), duree);
        Rapport r = new Simulation(hote, port, infirmier, medecins, arrivees, acceleration, graine).executer(duree);
        System.out.println(r.texte());
        System.exit(r.erreurs() == 0 ? 0 : 1);
    }

    private static Simulation.Compte compte(String loginMdp) {
        int i = loginMdp.indexOf(':');
        if (i < 0) {
            throw new IllegalArgumentException("Format attendu login:motdepasse");
        }
        return new Simulation.Compte(loginMdp.substring(0, i), loginMdp.substring(i + 1));
    }
}
