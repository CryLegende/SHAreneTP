package org.Cry_Legende.sHAreneTP;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Le choix du point d'arrivée : au hasard parmi les points les plus éloignés des combattants. */
final class Eloignement {

    private Eloignement() {
    }

    /**
     * Le numéro du point choisi.
     *
     * @param distances pour chaque point, la distance au combattant le plus proche (infinie : personne dans son monde)
     * @param choix     parmi combien de points les plus éloignés tirer au hasard (au moins 1)
     */
    static int choisir(double[] distances, int choix, Random hasard) {
        List<Integer> ordre = new ArrayList<>(distances.length);
        for (int i = 0; i < distances.length; i++) {
            ordre.add(i);
        }
        ordre.sort((a, b) -> Double.compare(distances[b], distances[a]));
        int parmi = Math.max(1, Math.min(choix, distances.length));
        // à égalité avec le dernier retenu (personne nulle part : tous les points), tous restent candidats
        double seuil = distances[ordre.get(parmi - 1)];
        while (parmi < distances.length && distances[ordre.get(parmi)] == seuil) {
            parmi++;
        }
        return ordre.get(hasard.nextInt(parmi));
    }
}
