// Salle d'attente : liste des patients dans l'ordre de passage, chacun avec sa jauge d'échéance.

import { h, heure, duree } from './ui.js';
import { NIVEAUX, NOM_FILIERE, minutesDepuis, nomComplet } from './modele.js';
import { maintenant as horlogeServeur } from './horloge.js';

/**
 * Situation d'un patient par rapport à son délai.
 * ecoule : part du délai consommée (0 à 1) ; depasse : dépassement rapporté au délai (0 à 1, plafonné).
 */
export function situation(p, maintenant = horlogeServeur()) {
  const attente = minutesDepuis(p.arrivee, maintenant);
  const delai = NIVEAUX[p.niveau].delai;
  const reste = Math.floor((p.echeance - maintenant) / 60000);
  const retard = reste < 0 ? -reste : 0;
  // Pour le rouge (délai nul), le dépassement se lit sur une échelle de 30 minutes.
  const base = delai || 30;
  return {
    attente,
    reste,
    retard,
    ecoule: delai === 0 ? 1 : Math.min(1, attente / delai),
    depasse: Math.min(1, retard / base),
  };
}

function libelleStatut(p, s) {
  if (s.retard > 0) return `retard ${duree(s.retard)}`;
  if (p.niveau === 1) return 'à voir immédiatement';
  return `reste ${duree(s.reste)}`;
}

function jauge(p, s) {
  const delai = NIVEAUX[p.niveau].delai;
  const description = p.niveau === 1
    ? `Niveau immédiat, attend depuis ${duree(s.attente)}`
    : `Attend depuis ${duree(s.attente)} sur un délai de ${duree(delai)}`
      + (s.retard > 0 ? `, retard de ${duree(s.retard)}` : '');
  return h('div', { class: 'jauge', role: 'img', 'aria-label': description,
    style: { '--ecoule': s.ecoule, '--depasse': s.depasse } },
  h('span', { class: 'ecoule' }),
  h('span', { class: 'depasse' }));
}

/**
 * Construit la liste. action(p) peut renvoyer un bouton à placer en bout de ligne.
 */
export function rendreFile(patients, { action, horsFiliere, vide } = {}) {
  if (patients.length === 0) {
    return h('p', { class: 'vide' }, vide ?? 'Personne en salle d\'attente.');
  }
  const maintenant = horlogeServeur();
  return h('ol', { class: 'file', 'aria-label': 'Patients en attente, dans l\'ordre de passage' },
    patients.map((p, i) => {
      const s = situation(p, maintenant);
      const n = NIVEAUX[p.niveau];
      const autre = horsFiliere?.(p);
      return h('li', { class: `niveau-${p.niveau}${s.retard > 0 ? ' en-retard' : ''}${autre ? ' autre-filiere' : ''}`, 'data-id': p.id },
        h('span', { class: 'rang' }, i + 1),
        h('span', { class: 'pastille', title: `${n.couleur} : ${n.libelle}` }, p.niveau,
          h('span', { class: 'sr' }, ` ${n.couleur}`)),
        h('div', { class: 'identite' },
          h('strong', {}, nomComplet(p),
            p.filiere ? h('span', { class: 'filiere' }, NOM_FILIERE[p.filiere] ?? p.filiere) : ''),
          h('span', {}, `${p.motif}, arrivé(e) à ${heure(p.arrivee)}`)),
        jauge(p, s),
        h('div', { class: 'temps' },
          h('strong', {}, duree(s.attente)),
          h('span', {}, libelleStatut(p, s))),
        action ? h('div', { class: 'actions' }, action(p)) : h('div'));
    }));
}

/** Phrase de synthèse au-dessus de la liste. */
export function resumeFile(patients) {
  if (patients.length === 0) return h('p', { class: 'resume' }, 'Aucune attente');
  const maintenant = horlogeServeur();
  const enRetard = patients.filter((p) => situation(p, maintenant).retard > 0).length;
  return h('p', { class: 'resume' },
    `${patients.length} patient${patients.length > 1 ? 's' : ''} en attente`,
    enRetard > 0 ? [', dont ', h('strong', {}, `${enRetard} au-delà du délai`)] : '');
}
