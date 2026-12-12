// Évaluation par l'IOA : constantes, aide au tri, niveau, commentaire.
// Deux présentations du même formulaire : intégré à l'écran (premier tri) ou en dialogue (re-tri).

import { commande } from './api.js';
import { h, vider, duree, annoncer, dialogue, regrouper } from './ui.js';
import { NIVEAUX, FILIERES, NOM_FILIERE, versDossier, nomComplet } from './modele.js';

// Ordre des 9 constantes attendu par le serveur (TRIER, RETRIER, SUGGERER_NIVEAU)
const CONSTANTES = [
  ['tas', 'TA systolique', 'mmHg', 40, 300, 1],
  ['tad', 'TA diastolique', 'mmHg', 20, 200, 1],
  ['fc', 'Fréq. cardiaque', '/min', 20, 250, 1],
  ['fr', 'Fréq. respiratoire', '/min', 4, 80, 1],
  ['spo2', 'Saturation', '%', 50, 100, 1],
  ['temp', 'Température', '°C', 30, 45, 0.1],
  ['douleur', 'Douleur', '0-10', 0, 10, 1],
  ['glasgow', 'Glasgow', '3-15', 3, 15, 1],
  ['glycemie', 'Glycémie', 'g/L', 0.2, 6, 0.01],
];

/** Construit les champs du tri et la logique de validation, sans les placer. */
function construire(p, mode) {
  const champs = {};
  const grille = h('div', { class: 'constantes' }, CONSTANTES.map(([cle, lib, unite, min, max, pas]) => {
    champs[cle] = h('input', { type: 'number', name: cle, min, max, step: pas, inputmode: 'decimal' });
    return h('label', { class: 'champ' }, h('span', {}, `${lib} (${unite})`), champs[cle]);
  }));
  const valeurs = () => CONSTANTES.map(([cle]) => champs[cle].value.trim());

  const alerteDossier = h('div', { class: 'rappel-dossier', 'aria-live': 'polite' });
  const suggestion = h('div', { class: 'suggestion calme', 'aria-live': 'polite' },
    h('strong', {}, 'Aide au tri'), h('p', { class: 'raisons' }, 'Saisissez les constantes pour obtenir une proposition.'));
  const avertissement = h('p', { class: 'avertissement', hidden: true });
  const commentaire = h('textarea', { name: 'commentaire', rows: 3, autocomplete: 'off',
    placeholder: mode === 'RETRIER' ? 'Exemple : douleur thoracique apparue en salle' : 'Observation de tri' });
  let niveauSuggere = null;
  let choixManuel = Boolean(p.niveau);
  const surChangement = [];

  const choix = h('fieldset', { class: 'choix' },
    h('legend', { class: 'sr' }, 'Niveau de tri'),
    Object.entries(NIVEAUX).map(([n, v]) => h('label', { class: `niveau-${n}`, 'data-niveau': n },
      h('input', { type: 'radio', name: 'niveau', value: n, checked: Number(n) === p.niveau }),
      h('span', { class: 'pastille' }, n),
      h('span', { class: 'libelle-choix' }, `${v.couleur}, ${v.libelle.toLowerCase()}`),
      h('span', { class: 'delai-choix' }, `${v.delai} min`),
      h('span', { class: 'etiquette-suggere', hidden: true }, 'Proposé'))));

  const niveauChoisi = () => Number(choix.querySelector('input:checked')?.value) || null;

  // Filière vers laquelle le patient est orienté (le médecin de cette filière l'appellera)
  const filieres = h('fieldset', { class: 'choix filieres' },
    h('legend', {}, 'Filière de soins'),
    FILIERES.map(([code, libelle]) => h('label', {},
      h('input', { type: 'radio', name: 'filiere', value: code, checked: code === (p.filiere ?? 'MEDECINE') }),
      h('span', {}, libelle))));
  const filiereChoisie = () => filieres.querySelector('input:checked')?.value ?? 'MEDECINE';

  function verifierEcart() {
    const choisi = niveauChoisi();
    const moinsUrgent = niveauSuggere && choisi && choisi > niveauSuggere;
    avertissement.hidden = !moinsUrgent;
    if (moinsUrgent) {
      avertissement.textContent = `Niveau moins urgent que la proposition (${niveauSuggere}) : indiquez pourquoi dans le commentaire.`;
    }
    surChangement.forEach((f) => f(choisi));
    return moinsUrgent;
  }
  choix.addEventListener('change', () => { choixManuel = true; verifierEcart(); });

  const actualiserSuggestion = regrouper(async () => {
    const v = valeurs();
    choix.querySelectorAll('.etiquette-suggere').forEach((e) => { e.hidden = true; });
    if (v.every((x) => x === '')) {
      niveauSuggere = null;
      suggestion.className = 'suggestion calme';
      vider(suggestion, h('strong', {}, 'Aide au tri'), h('p', { class: 'raisons' }, 'Saisissez les constantes pour obtenir une proposition.'));
      verifierEcart();
      return;
    }
    try {
      const [niveau, ...raisons] = await commande('SUGGERER_NIVEAU', ...v);
      niveauSuggere = niveau == null || niveau === '' ? null : Number(niveau);
      if (niveauSuggere) {
        const n = NIVEAUX[niveauSuggere];
        suggestion.className = 'suggestion';
        vider(suggestion,
          h('strong', {}, `Aide au tri : niveau ${niveauSuggere}, ${n.libelle.toLowerCase()}`),
          h('p', { class: 'raisons' }, raisons.join(' · ')));
        choix.querySelector(`[data-niveau="${niveauSuggere}"] .etiquette-suggere`).hidden = false;
        if (!choixManuel) choix.querySelector(`input[value="${niveauSuggere}"]`).checked = true;
      } else {
        suggestion.className = 'suggestion calme';
        vider(suggestion, h('strong', {}, 'Aide au tri : aucune constante préoccupante'),
          h('p', { class: 'raisons' }, 'Le niveau dépend du motif et de votre examen clinique.'));
      }
      verifierEcart();
    } catch (err) {
      // Une valeur hors limites : le message du serveur explique laquelle
      suggestion.className = 'suggestion erreur';
      vider(suggestion, h('strong', {}, 'Valeur à vérifier'), h('p', { class: 'raisons' }, err.message));
    }
  }, 300);
  grille.addEventListener('input', actualiserSuggestion);

  // Rappel du dossier : allergies et antécédents, utiles dès le tri
  commande('DOSSIER', p.patientId).then((d) => {
    const dossier = versDossier(d);
    vider(alerteDossier,
      dossier.allergies ? h('p', { class: 'allergie' }, h('strong', {}, 'Allergies : '), dossier.allergies) : null,
      dossier.antecedents ? h('p', {}, h('strong', {}, 'Antécédents : '), dossier.antecedents) : null);
  }).catch(() => {});

  const contenu = [
    alerteDossier,
    h('fieldset', { class: 'groupe-constantes' }, h('legend', { class: 'sr' }, 'Constantes'), grille),
    suggestion,
    choix,
    avertissement,
    filieres,
    h('label', { class: 'champ' }, h('span', {}, 'Commentaire'), commentaire),
  ];

  async function valider() {
    const niveau = niveauChoisi();
    if (!niveau) throw new Error('Choisissez un niveau de tri.');
    if (verifierEcart() && !commentaire.value.trim()) {
      commentaire.focus();
      throw new Error('Justifiez dans le commentaire le choix d\'un niveau moins urgent que la proposition.');
    }
    const filiere = filiereChoisie();
    await commande(mode, p.id, niveau, ...valeurs(), commentaire.value.trim(), filiere);
    const n = NIVEAUX[niveau];
    annoncer(`${nomComplet(p)} : niveau ${niveau}, ${n.couleur.toLowerCase()}${n.delai ? `, délai ${duree(n.delai)}` : ', immédiat'}`
      + `, filière ${NOM_FILIERE[filiere].toLowerCase()}.`, { niveau });
  }

  return { contenu, valider, champs, niveauChoisi, surChangement };
}

/** Formulaire de tri intégré à l'écran de l'IOA. */
export function panneauTri(p, surFin) {
  const t = construire(p, 'TRIER');
  const message = h('p', { class: 'message', role: 'alert', hidden: true });
  const bouton = h('button', { class: 'bouton principal', type: 'submit' }, 'Valider le niveau');
  const majBouton = (n) => { bouton.textContent = n ? `Valider le niveau ${n}` : 'Valider le niveau'; };
  t.surChangement.push(majBouton);
  majBouton(t.niveauChoisi());

  const form = h('form', { class: 'volet panneau-tri', novalidate: true, 'aria-labelledby': 'titre-tri' },
    h('h2', { id: 'titre-tri' }, `Trier : ${nomComplet(p)}`),
    h('p', { class: 'motif-tri' }, p.motif),
    t.contenu,
    message,
    bouton);
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    message.hidden = true;
    bouton.disabled = true;
    try {
      await t.valider();
      surFin?.();
    } catch (err) {
      message.textContent = err.message;
      message.hidden = false;
    } finally {
      bouton.disabled = false;
    }
  });
  return { element: form, focus: () => t.champs.tas.focus() };
}

/** Re-tri d'un patient déjà en salle d'attente, dans un dialogue. */
export function ouvrirTri(p, mode, surFin) {
  const t = construire(p, mode);
  dialogue({
    titre: `${mode === 'RETRIER' ? 'Re-trier' : 'Trier'} ${nomComplet(p)}`,
    sousTitre: `Motif : ${p.motif}`,
    libelleValider: mode === 'RETRIER' ? 'Enregistrer le nouveau niveau' : 'Enregistrer le tri',
    large: true,
    contenu: t.contenu,
    valider: async () => {
      await t.valider();
      surFin?.();
    },
  });
  queueMicrotask(() => t.champs.tas.focus());
}
