// Accès au serveur : une seule route de commandes + un flux d'événements.

import { recaler } from './horloge.js';

export class ErreurApi extends Error {
  constructor(code, message, statut) {
    super(message);
    this.code = code;
    this.statut = statut;
  }
}

/**
 * Envoie une commande du protocole et renvoie ses données :
 * un tableau de champs (réponse simple) ou un tableau de lignes (réponse en liste).
 */
export async function commande(nom, ...args) {
  let reponse;
  try {
    reponse = await fetch('/api/commande', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-Urgences': '1' },
      body: JSON.stringify({ commande: nom, arguments: args.map((a) => (a == null ? '' : String(a))) }),
    });
  } catch {
    throw new ErreurApi('RESEAU', 'Serveur injoignable. Vérifiez la connexion réseau.', 0);
  }
  let json;
  try {
    json = await reponse.json();
  } catch {
    throw new ErreurApi('RESEAU', 'Réponse illisible du serveur.', reponse.status);
  }
  if (!json.ok) {
    if (json.code === 'NON_AUTHENTIFIE' && nom !== 'CONNEXION') {
      window.dispatchEvent(new CustomEvent('session-expiree', { detail: json.message }));
    }
    throw new ErreurApi(json.code, json.message, reponse.status);
  }
  return json.lignes ?? json.donnees;
}

/** Utilisateur de la session en cours, ou null. */
export async function sessionCourante() {
  try {
    const r = await fetch('/api/session', { credentials: 'same-origin' });
    if (!r.ok) return null;
    const json = await r.json();
    recaler(json.maintenant);
    return json.donnees ?? null;
  } catch {
    return null;
  }
}

/**
 * Ouvre le flux des notifications. EventSource se reconnecte tout seul ;
 * surEtat reçoit « direct » ou « coupe ».
 */
export function ecouterEvenements(surEvenement, surEtat) {
  const source = new EventSource('/api/evenements');
  source.addEventListener('urgences', (e) => surEvenement(JSON.parse(e.data)));
  source.addEventListener('open', () => surEtat('direct'));
  source.addEventListener('error', () => surEtat('coupe'));
  return () => source.close();
}
