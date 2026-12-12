// Écran de connexion : une carte centrée avec le logo du service.

import { commande } from '../api.js';
import { h } from '../ui.js';

// Base de démonstration : une adresse par compte, pour ouvrir tous les postes en même temps
// (chaque adresse garde sa propre session). L'identifiant est proposé d'avance, il reste modifiable.
const POSTES = {
  'localhost': ['admin', 'Administration'],
  '127.0.0.1': ['accueil', 'Accueil 1 - Leila IDRISSI'],
  '127.0.0.2': ['accueil2', 'Accueil 2 - Hamza BENJELLOUN'],
  '127.0.0.3': ['ioa', 'Infirmière 1 - Sophie MARTIN'],
  '127.0.0.4': ['ioa2', 'Infirmier 2 - Youssef ALAMI'],
  '127.0.0.5': ['ioa3', 'Infirmière 3 - Nadia CHAOUI'],
  '127.0.0.6': ['doc', 'Médecin 1 - Dr Karim BENALI, médecine'],
  '127.0.0.7': ['doc2', 'Médecin 2 - Dr Amine EL FASSI, traumatologie'],
  '127.0.0.8': ['doc3', 'Médecin 3 - Dr Salma NAJI, pédiatrie'],
  '127.0.0.9': ['doc4', 'Médecin 4 - Dr Omar TAHIRI, polyvalent'],
};

export function ecranConnexion({ surConnexion, message }) {
  const poste = POSTES[location.hostname];
  const identifiant = h('input', { type: 'text', name: 'identifiant', autocomplete: 'username', required: true,
    autocapitalize: 'none', spellcheck: 'false' });
  const motDePasse = h('input', { type: 'password', name: 'mdp', autocomplete: 'current-password', required: true });
  if (poste) identifiant.value = poste[0];
  const voir = h('input', { type: 'checkbox' });
  voir.addEventListener('change', () => { motDePasse.type = voir.checked ? 'text' : 'password'; });
  const erreur = h('p', { class: 'message', role: 'alert', hidden: !message }, message ?? '');
  const bouton = h('button', { class: 'bouton principal', type: 'submit' }, 'Se connecter');

  const formulaire = h('form', { class: 'formulaire-connexion', novalidate: true },
    h('h1', { class: 'marque' }, h('span', { class: 'croix', 'aria-hidden': 'true' }), 'Urgences'),
    poste ? h('p', { class: 'astuce' }, 'Poste : ' + poste[1]) : null,
    erreur,
    h('label', { class: 'champ' }, h('span', {}, 'Identifiant'), identifiant),
    h('label', { class: 'champ' }, h('span', {}, 'Mot de passe'), motDePasse),
    h('label', { class: 'case' }, voir, 'Afficher le mot de passe'),
    bouton,
    h('p', { class: 'astuce' }, 'Clavier AZERTY : tapez les chiffres avec la touche Maj ou le pavé numérique.'),
    h('details', {},
      h('summary', {}, 'Pas encore de compte ?'),
      h('p', {}, 'Les comptes sont créés par l\'administration du service. Au premier démarrage, '
        + 'connectez-vous avec le compte « admin » défini lors du lancement du serveur.')));

  formulaire.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!identifiant.value.trim() || !motDePasse.value) {
      erreur.textContent = 'Saisissez votre identifiant et votre mot de passe.';
      erreur.hidden = false;
      return;
    }
    bouton.disabled = true;
    bouton.textContent = 'Connexion…';
    try {
      const donnees = await commande('CONNEXION', identifiant.value.trim(), motDePasse.value);
      surConnexion(donnees);
    } catch (err) {
      erreur.textContent = err.code === 'IDENTIFIANTS_INVALIDES'
        ? 'Identifiant ou mot de passe incorrect. Vérifiez les majuscules et, sur un clavier AZERTY, '
          + 'tapez les chiffres avec Maj ou le pavé numérique (cochez « Afficher le mot de passe » pour contrôler).'
        : err.message;
      erreur.hidden = false;
      motDePasse.value = '';
      motDePasse.focus();
      bouton.disabled = false;
      bouton.textContent = 'Se connecter';
    }
  });

  queueMicrotask(() => (poste ? motDePasse : identifiant).focus());

  return h('div', { class: 'connexion' }, h('main', { id: 'contenu' }, formulaire));
}
