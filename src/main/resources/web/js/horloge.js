// Heure de référence : celle du serveur.
// Les arrivées et les échéances sont horodatées par le serveur. Si le poste n'a pas la même heure
// (pendule mal réglée, règles de fuseau horaire différentes), les attentes seraient fausses.
// On mesure donc l'écart une fois, puis on l'applique partout.

let decalage = 0;

export function recaler(texteServeur) {
  if (texteServeur) decalage = new Date(texteServeur) - Date.now();
}

/** « Maintenant » selon le serveur. */
export const maintenant = () => new Date(Date.now() + decalage);
