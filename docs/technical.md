# Documentation technique — Campus360

Campus360 est une application web de gestion de la vie étudiante : consultation
des événements et des clubs, inscriptions, gestion des adhésions et outils
d’administration. Cette page décrit l’architecture effectivement implémentée.
Pour le contrat REST détaillé et les décisions produit D01-D09, voir la
[documentation de conception de l’API](api/README.md).

## Architecture

```mermaid
flowchart LR
    Browser[Navigateur React] -->|HTTP /api/| Nginx[Nginx ou proxy Vite]
    Nginx -->|JSON, multipart| Backend[API Spring Boot]
    Backend -->|SQL via JdbcTemplate| PostgreSQL[(PostgreSQL)]
    Backend -->|SMTP| Mail[Mailpit en démonstration]
    Backend -->|fichiers image| Uploads[(Volume uploaded_images)]
```

| Composant | Technologies | Responsabilité |
| --- | --- | --- |
| Interface | React 19, JavaScript ES modules, Vite 8 | Pages publiques, parcours d’authentification, espaces étudiant, organisateur et administrateur. |
| API | Java 21, Spring Boot 4, Spring MVC, Security, Validation, JDBC | Contrôleurs REST, règles métier, sessions, validation, accès SQL et envoi différé des courriels. |
| Données | PostgreSQL 17, Flyway | Persistance relationnelle et migrations versionnées. |
| Déploiement | Docker Compose, Nginx | Construction des images, routage `/api/`, stockage persistant et lancement local intégré. |
| Courriels | SMTP ; Mailpit en démonstration | Livraison des codes OTP et confirmations d’inscription. |

Le backend est organisé sous `backend/src/main/java/ma/usms/campus360/` :

- `controller/` : contrôleurs REST.
- `dto/` : objets de requête validés et réponses typées explicites, notamment
  l’état de santé.
- `service/` : authentification, autorisations et règles métier.
- `repository/JdbcRepository.java` : accès JDBC et conversion des noms de
  colonnes SQL en propriétés camelCase.
- `exception/` : erreurs métier et réponses d’erreur REST.
- `config/` : sécurité, sessions et données de démonstration.

L’application Spring démarre depuis `Campus360Application`; le nom du profil
`demo` reste réservé à l’initialisation locale des données de démonstration.

La persistance est écrite en SQL avec `JdbcTemplate` ; les dépendances JPA
présentes dans le projet ne signifient pas que les entités JPA sont utilisées
pour les opérations métier. `spring.jpa.hibernate.ddl-auto=validate` vérifie
le schéma, tandis que Flyway en est le mécanisme de création et d’évolution.

Le frontend est sous `frontend/src/`. `App.jsx` sélectionne les pages selon le
fragment d’URL (`#/...`) et le rôle du compte. `api.js` centralise les appels
REST, le jeton CSRF, la sérialisation JSON, les erreurs et l’import d’images.
Les vues sont réparties entre `pages/`, les composants partagés entre `ui/`.

### Navigation de l’interface

La navigation est gérée côté client avec le fragment de l’URL, par exemple
`http://localhost:8080/#/events`. Le hook `useLocation` écoute l’événement
`hashchange` ; il n’y a pas de routeur côté serveur. Nginx renvoie par ailleurs
les chemins web vers `index.html` pour le chargement direct de l’application.

| Écran | URL après `#` | Accès |
| --- | --- | --- |
| Accueil, catalogue, fiche événement | `/home`, `/events`, `/events/{id}` | Public |
| Annuaire et fiche club | `/clubs`, `/clubs/{id}` | Public |
| Connexion, inscription et vérification OTP | `/login`, `/register`, `/verify` | Public |
| Profil, planning, inscriptions, adhésions | `/profile`, `/planning`, `/registrations`, `/memberships` | Étudiant |
| Tableau organisateur, événements, création | `/manage`, `/manage/events`, `/manage/events/new` | Annonceur ou responsable d’au moins un club |
| Membres du club | `/manage/members` | Responsable de club |
| Événements, clubs et comptes administrés | `/admin/events`, `/admin/clubs`, `/admin/users` | Administrateur |

`App.jsx` relit `/me` quand le chemin change pour résoudre la session. Si une
requête API reçoit `401`, `api.js` émet `campus360:session-expired` et
l’interface repasse à l’état déconnecté. Une page protégée sans session mène
au formulaire de connexion ; l’URL de retour est conservée pour reprendre la
navigation après authentification.

## Flux applicatifs

### Authentification et comptes

1. L’inscription crée un compte étudiant associé à une adresse `@usms.ac.ma` et
   enregistre le mot de passe sous forme de hash BCrypt.
2. Un code OTP à six chiffres est envoyé via une file de courriels persistée
   en base. Il expire après 15 minutes ; après cinq essais infructueux, un
   nouveau code est nécessaire. Le renvoi est limité à une demande par minute.
3. La connexion crée une session serveur et un cookie `HttpOnly`, avec
   renouvellement de l’identifiant de session. La durée d’inactivité maximale
   configurée est de 30 minutes.
4. Les rôles globaux sont `ETUDIANT`, `ANNONCEUR` et `ADMINISTRATEUR`.
   Le rôle `RESPONSABLE` est une adhésion acceptée à un club, et non un rôle
   global.

Les mutations sont protégées contre les requêtes CSRF : le client lit
`GET /api/v1/auth/csrf`, puis envoie le jeton dans `X-XSRF-TOKEN`. Les cookies
de session sont `HttpOnly` et `SameSite=Lax`. Les accès sensibles vérifient le
compte actif/vérifié et le rôle, ainsi que la responsabilité du club ou la
propriété de l’événement lorsque nécessaire.

La chaîne d’authentification est une session Spring Security côté serveur,
pas un jeton JWT. Le mot de passe est encodé avec BCrypt ; le code OTP est lui
aussi conservé sous forme de hash. Le changement de rôle ou la désactivation
d’un compte par l’administrateur expire les sessions existantes de ce compte.
Le filtre de révocation invalide la session expirée lors de la requête
suivante.

### Matrice d’autorisations

Les contrôles de rôle ne reposent pas uniquement sur l’affichage conditionnel
des écrans : les services valident aussi le rôle et la propriété côté serveur.

| Opération | Visiteur | Étudiant | Responsable de club | Annonceur | Administrateur |
| --- | --- | --- | --- | --- | --- |
| Parcourir les clubs actifs et événements publiés | Oui | Oui | Oui | Oui | Oui |
| Créer et gérer son profil étudiant | Non | Oui | Oui | Non | Non |
| Demander une adhésion à un club | Non | Oui | Oui | Non | Non |
| Décider des demandes et gérer les membres | Non | Non | Son club | Non | Non |
| Créer et gérer les événements | Non | Non | Événements de son club | Événements de son organisme | Non |
| Gérer les fiches officielles des clubs | Non | Non | Non | Non | Oui |
| Gérer les comptes et modérer les événements | Non | Non | Non | Non | Oui |
| Importer une image | Non | Oui | Oui | Non | Oui |

Un étudiant responsable garde le rôle global `ETUDIANT`. Ses permissions
additionnelles viennent d’une adhésion `ACCEPTE` dont le rôle dans le club est
`RESPONSABLE`. L’administration peut désigner un responsable, mais les
opérations de gestion des membres demeurent réservées au responsable du club.

### Clubs et adhésions

Les fiches publiques ne listent que les clubs actifs. L’administration crée ou
modifie les clubs et attribue leurs responsables. Un étudiant demande à
rejoindre un club ; son responsable accepte ou refuse la demande, et peut
retirer une adhésion acceptée. Une paire étudiant/club ne peut avoir qu’une
ligne d’adhésion : une demande refusée peut être soumise de nouveau.

### Événements et inscriptions

Un organisateur est soit un annonceur publiant pour son organisme, soit un
étudiant responsable publiant pour son club. Le rattachement de l’événement à
son organisateur est fixé à la création.

Le catalogue public ne retourne que les événements `PUBLIE`. La disponibilité
`OUVERT` / `COMPLET` est calculée selon la capacité et le nombre d’inscriptions
`CONFIRMEE`. Les inscriptions, annulations et changements de capacité
verrouillent la ligne de l’événement en base afin d’éviter de dépasser la
capacité lors d’opérations concurrentes. La capacité ne peut être abaissée
sous le nombre d’inscriptions confirmées.

Les statuts d’événement utilisés sont `BROUILLON`, `PUBLIE`, `ANNULE` et
`SUSPENDU`. Les organisateurs peuvent publier directement et modifier leurs
événements ; la suspension, le rétablissement, la validation d’un brouillon
et le retrait administratif sont réservés aux administrateurs. Une
suspension retire l’événement du catalogue et empêche les nouvelles
inscriptions sans supprimer les inscriptions existantes. Les dates sont
stockées comme instants avec fuseau ; les dates locales destinées à l’affichage
sont calculées dans `Africa/Casablanca`.

Pour une mutation d’événement, le service verrouille la ligne de l’événement
avec `SELECT ... FOR UPDATE`, puis contrôle les inscriptions confirmées. La
réservation et la modification de capacité utilisent donc la même ligne comme
point de synchronisation. Les inscriptions annulées restent dans l’historique
et peuvent être réactivées par une nouvelle inscription ; la contrainte
d’unicité étudiant/événement évite les doublons.

Les transitions administratives sont les suivantes :

| Action | États de départ | État obtenu |
| --- | --- | --- |
| Valider un brouillon | `BROUILLON` ou `PUBLIE` (appel répétable) | `PUBLIE` |
| Suspendre | `PUBLIE` ou `SUSPENDU` (appel répétable) | `SUSPENDU` |
| Rétablir | `SUSPENDU` ou `PUBLIE` (appel répétable) | `PUBLIE` |
| Retirer | Tout événement existant | `ANNULE` |

Une transition administrative répétée vers le même état est idempotente.
Les modifications d’un événement suspendu peuvent en changer le contenu,
mais doivent conserver `SUSPENDU` ; seul l’administrateur peut le rétablir.

### Images et courriels

Les images importées sont des PNG ou JPEG de 2 Mo maximum, avec des dimensions
maximales de 4096 × 4096 pixels. Elles sont nommées par UUID et stockées dans
le répertoire configuré par `UPLOAD_DIR`. La table `uploaded_media` relie
chaque fichier à son propriétaire et définit s’il est publiquement lisible :
les photos de profil sont privées, les logos administratifs sont publics.

Les OTP et confirmations d’inscription sont d’abord insérés dans
`outbound_email`. Un traitement planifié tente d’envoyer jusqu’à dix messages
toutes les cinq secondes ; en cas d’échec, il réessaie après 30 secondes.
Mailpit remplace le serveur de courrier externe dans la configuration Docker
de démonstration.

## API REST

Toutes les routes sont préfixées par `/api/v1`. Les objets et réponses métier
sont en JSON ; l’import de fichier utilise `multipart/form-data`. Les routes
de lecture publique sont accessibles sans session ; les autres nécessitent
une session valide, et les services contrôlent les rôles et propriétés.

| Domaine | Routes principales | Accès |
| --- | --- | --- |
| Santé | `GET /health` | Public ; contrôle également la connexion à PostgreSQL. |
| Authentification | `GET /auth/csrf`, `POST /auth/register`, `POST /auth/verify`, `POST /auth/verification/resend`, `POST /auth/session`, `DELETE /auth/session` | Routes d’authentification publiques ; la déconnexion invalide la session courante. |
| Compte | `GET /me`, `PATCH /me/profile` | Session ; profil étudiant réservé au rôle étudiant. |
| Administration des comptes | `GET /admin/users`, `PATCH /admin/users/{id}` | Administrateur. Suspension ou changement de rôle révoque les sessions existantes du compte. |
| Clubs | `GET /clubs`, `GET /clubs/{id}` | Public ; uniquement les clubs actifs. |
| Gestion des clubs | `GET /admin/clubs`, `POST /admin/clubs`, `PUT /admin/clubs/{id}`, `PUT /admin/clubs/{id}/responsible` | Administrateur. |
| Adhésions | `POST /clubs/{id}/memberships`, `GET /me/memberships` | Étudiant. |
| Gestion des adhésions | `GET /clubs/{id}/memberships`, `PATCH /clubs/{id}/memberships/{membershipId}`, `DELETE /clubs/{id}/memberships/{membershipId}` | Responsable du club concerné. |
| Événements publics | `GET /events`, `GET /events/{id}` | Public ; le catalogue accepte `q`, `categorie`, `date`, `clubId`, `disponibles`. |
| Gestion des événements | `GET /managed/events`, `POST /events`, `PUT /events/{id}` | Organisateur propriétaire ou responsable du club. |
| Inscriptions | `POST /events/{id}/registrations`, `GET /me/registrations`, `DELETE /me/registrations/{id}` | Étudiant ; suppression logique de l’inscription par passage à `ANNULEE`. |
| Modération | `GET /admin/events`, `POST /admin/events/{id}/withdraw`, `POST /admin/events/{id}/suspend`, `POST /admin/events/{id}/restore`, `POST /admin/events/{id}/validate` | Administrateur. |
| Médias | `POST /media`, `GET /media/{name}` | Import par étudiant ou administrateur ; lecture selon les métadonnées d’accès du fichier. |

Les erreurs métier et de validation utilisent `application/problem+json`.
Les réponses contiennent notamment `status`, `detail`, et selon le cas `code`
et `errors`. Les statuts courants comprennent `400` (requête invalide), `401`
(session requise), `403` (autorisation refusée), `404` (ressource absente),
`409` (conflit métier), `413` (fichier trop volumineux) et `422` (validation).

### Paramètres et corps principaux

Les noms de propriétés JSON suivent les noms camelCase des DTO et des résultats
SQL. Les dates envoyées dans les mutations d’événement doivent inclure leur
offset, idéalement sous forme ISO 8601, par exemple
`2026-12-10T14:00:00+01:00`. L’API renvoie les instants et ajoute
`dateHeureDebutCampus` / `dateHeureFinCampus` pour l’affichage local au Maroc.

| Route | Paramètres/corps attendus | Résultat nominal |
| --- | --- | --- |
| `POST /auth/register` | `nom`, `prenom`, `email`, `motDePasse`, facultatif `cneApogee` | `201` avec `email` et `estVerifie:false` |
| `POST /auth/verify` | `email`, `code` à six chiffres | `204` |
| `POST /auth/session` | `email`, `motDePasse` | Compte courant ; pose la session |
| `PATCH /me/profile` | `filiere`, `niveau`, `centresInteret`, facultatif `photoProfil` | Profil courant actualisé |
| `POST /clubs/{id}/memberships` | Aucun corps | `201` avec l’adhésion créée |
| `PATCH /clubs/{id}/memberships/{membershipId}` | `statut`: `ACCEPTE` ou `REFUSE` | `204` |
| `POST /events` et `PUT /events/{id}` | `titre`, `description`, `categorie`, `dateHeureDebut`, `dateHeureFin`, `lieu`, `capaciteMax`, `statut`; `clubId` pour un responsable | Événement créé ou modifié |
| `POST /events/{id}/registrations` | Aucun corps | `201` avec inscription et événement |
| `POST /media` | Champ multipart `image` | `201` avec l’URL média |

Les critères du catalogue sont combinables. Exemple de recherche :
`GET /api/v1/events?q=atelier&categorie=Technologie&date=2026-12-10&clubId={uuid}&disponibles=true`.
La date est interprétée dans le fuseau `Africa/Casablanca`. Pour la liste
administrative des comptes, `GET /api/v1/admin/users` accepte `q`, `role`
(`ETUDIANT`, `ANNONCEUR` ou `ADMINISTRATEUR`) et `actif` (`true`/`false`).

Exemple de création d’un événement par un responsable. Le format ISO 8601 avec
offset est accepté ; l’interface convertit la valeur `datetime-local` saisie
dans le fuseau de l’appareil en instant UTC (`Z`) avant l’envoi :

```json
{
  "titre": "Atelier de programmation",
  "description": "Initiation pratique.",
  "categorie": "Technologie",
  "dateHeureDebut": "2026-12-10T14:00:00+01:00",
  "dateHeureFin": "2026-12-10T16:00:00+01:00",
  "lieu": "Salle informatique",
  "capaciteMax": 30,
  "statut": "PUBLIE",
  "clubId": "00000000-0000-0000-0000-000000000001"
}
```

Le corps accepté est contrôlé à deux niveaux : contraintes Bean Validation
(champs obligatoires, longueurs, UUID, date et capacité positive), puis règles
métier (rôle, propriété, statut, disponibilité et capacité courante). La
contrainte SQL reste la dernière protection contre les doublons et les
références invalides.

### Forme des réponses

`GET /me` retourne l’identité et le rôle du compte, les clubs auxquels
l’étudiant appartient avec son rôle dans chaque club, ainsi que les objets
`profile` et `organisation` utiles au rôle. Les listes de clubs ajoutent
`nombreMembres` ; la vue administrateur ajoute aussi les `responsables`.

Les réponses d’événement comprennent les colonnes métier de l’événement et
les données calculées par l’API, notamment `organisateur`,
`placesRestantes`, `dateHeureDebutCampus`, `dateHeureFinCampus` et `passe`.
`disponibilite` vaut `OUVERT` ou `COMPLET` pour un événement publié ; cette
valeur est dérivée des inscriptions confirmées, pas stockée en base. Les
statuts de l’inscription restent `CONFIRMEE` et `ANNULEE` ; le regroupement
dans les vues « passé » et « à venir » est déterminé par les dates.

Pour les erreurs métier, le corps `application/problem+json` contient
`status`, `detail` et un `code` stable défini par l’application. Les erreurs
de validation ont le code `VALIDATION` et peuvent inclure `errors`, une liste
de messages par champ. Les erreurs de contraintes d’intégrité sont renvoyées
comme un conflit `409` avec le code `CONFLICT`.

## Modèle de données et migrations

Les migrations versionnées se trouvent dans
`backend/src/main/resources/db/migration/`.

| Migration | Évolution |
| --- | --- |
| `V1__campus360_mvp1.sql` | Comptes et sous-profils, clubs, adhésions, événements, inscriptions, index et file de courriels. |
| `V2__approved_profile_and_club_fields.sql` | Photo de profil, contact et bureau des clubs, valeur par défaut des comptes actifs. |
| `V3__image_access_metadata.sql` | Métadonnées de propriété et de lecture publique des médias existants et futurs. |
| `V4__approved_event_suspension.sql` | Ajout du statut d’événement `SUSPENDU`. |
| `V5__university_email_domain.sql` | Passage des comptes existants à `@usms.ac.ma` et contrainte du nouveau domaine. |

Les contraintes SQL garantissent notamment l’unicité des adresses et des
adhésions/inscriptions, les domaines `@usms.ac.ma`, la capacité positive, la
cohérence de l’organisateur (un club ou un annonceur) et la fin d’événement
postérieure au début. Les dates sont stockées avec fuseau (`TIMESTAMPTZ`).

### Tables et relations métier

```mermaid
erDiagram
    utilisateur ||--o| etudiant : "profil étudiant"
    utilisateur ||--o| annonceur : "profil annonceur"
    utilisateur ||--o| administrateur : "profil administrateur"
    etudiant ||--o{ adhesion_club : "demande"
    club ||--o{ adhesion_club : "membres"
    club ||--o{ evenement : "organise"
    annonceur ||--o{ evenement : "organise"
    etudiant ||--o{ inscription : "réserve"
    evenement ||--o{ inscription : "participants"
    utilisateur ||--o{ uploaded_media : "possède"
```

| Table | Rôle et principales règles |
| --- | --- |
| `utilisateur` | Identité, adresse unique `@usms.ac.ma`, hash du mot de passe, rôle global, état de vérification et activation. |
| `etudiant` | Extension 1:1 de l’utilisateur étudiant : CNE, filière, niveau, centres d’intérêt et photo de profil. |
| `annonceur` | Extension 1:1 contenant l’organisme, son type et ses coordonnées. |
| `administrateur` | Extension 1:1 du compte administrateur. |
| `club` | Fiche officielle, catégorie, logo, contact, bureau et activation. |
| `adhesion_club` | Relation étudiant/club, statut de demande et rôle `MEMBRE` ou `RESPONSABLE` ; unique par étudiant et club. |
| `evenement` | Dates, lieu, capacité, statut et exactement un organisateur : club ou annonceur. |
| `inscription` | Relation étudiant/événement, date et statut `CONFIRMEE` ou `ANNULEE` ; unique par étudiant et événement. |
| `uploaded_media` | Nom UUID du fichier, propriétaire et indicateur `public_read`. Les octets de l’image sont conservés dans le volume, pas dans PostgreSQL. |
| `outbound_email` | Courriels en attente, destinataire, contenu et date de prochaine tentative. |

Les rôles des tables de profil partagent la clé primaire de `utilisateur` ;
les changements de rôle ne changent donc pas l’identifiant global utilisé
par les historiques, adhésions et inscriptions.

## Configuration et exécution

### Docker Compose (environnement intégré)

Depuis la racine du dépôt, créer `.env` à partir de `.env.example` et définir
des mots de passe locaux forts, distincts et non suivis par Git :

```powershell
Copy-Item .env.example .env
# Renseigner POSTGRES_PASSWORD et DEMO_ACCOUNT_PASSWORD dans .env
docker compose up --build -d
```

| Service | Adresse locale par défaut |
| --- | --- |
| Frontend (Nginx) | `http://localhost:8080` |
| API backend | `http://localhost:8081/api/v1` |
| PostgreSQL | `localhost:15432` |
| Interface Mailpit | `http://localhost:8025` |

Nginx sert l’application monopage et transmet `/api/` au backend. Les volumes
`postgres_data` et `uploaded_images` conservent respectivement la base et les
images. Le profil Spring `demo` charge le jeu de démonstration selon les règles
décrites dans [la documentation du jeu FPK](demo-fpk.md).

Les images Docker sont construites en plusieurs étapes. Le backend
compile avec Maven et Java 21, puis s’exécute dans une image JRE Alpine sous
un utilisateur non privilégié. Le frontend est construit avec Node.js 24,
puis servi par Nginx. Compose attend l’état sain de PostgreSQL avant de
démarrer le backend ; le frontend attend ensuite le contrôle de santé de l’API.
Les ports publiés par Compose sont liés à `127.0.0.1`.

### Développement frontend

Avec Node.js et les dépendances installées, lancer le serveur Vite :

```powershell
cd frontend
npm.cmd run dev
```

En développement, Vite transmet `/api` à `http://localhost:8081`. Les scripts
disponibles sont `npm.cmd run dev`, `npm.cmd run build`,
`npm.cmd run lint` et `npm.cmd run preview`.

### Variables serveur

Les principaux paramètres configurables sont :

| Variable | Usage | Valeur de développement par défaut |
| --- | --- | --- |
| `PORT` | Port HTTP du backend | `8081` hors Docker ; `8080` dans Compose. |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Connexion JDBC PostgreSQL | URL locale `jdbc:postgresql://localhost:15432/campus360`, utilisateur `campus360`. |
| `SPRING_PROFILES_ACTIVE` | Profil Spring ; `demo` active l’initialisation de démonstration | Défini à `demo` par Compose. |
| `DEMO_ACCOUNT_PASSWORD` | Mot de passe attribué aux comptes prédéfinis du seed | À fournir dans `.env` pour Compose. |
| `UPLOAD_DIR` | Répertoire persistant des images | `./uploads` hors Docker ; `/app/uploads` dans Compose. |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS` | Configuration du transport SMTP | Mailpit `mail:1025` dans Compose. |
| `CAMPUS360_MAIL_FROM` | Adresse d’expédition SMTP autorisée par le fournisseur | `campus360@usms.ac.ma` en démonstration locale. |
| `MAIL_TRANSPORT` | Transport sortant : `smtp` ou `graph` | `smtp` (Mailpit en démonstration). |
| `GRAPH_TENANT_ID`, `GRAPH_CLIENT_ID`, `GRAPH_CLIENT_SECRET`, `GRAPH_SENDER` | Authentification OAuth2 app-only et boîte d’expédition Microsoft Graph | Vides; requis avec `MAIL_TRANSPORT=graph`. |
| `COOKIE_SECURE` | Active l’attribut `Secure` du cookie de session | `false` par défaut ; à adapter si l’application est servie en HTTPS. |

Les valeurs de connexion réelles et mots de passe doivent être fournis par
l’environnement d’exécution ; aucun secret ne doit être ajouté au dépôt.
Pour Microsoft 365 professionnel, `MAIL_TRANSPORT=graph` utilise OAuth2
client credentials et l’API Microsoft Graph. L’application Entra doit recevoir
la permission applicative `Mail.Send` avec consentement administrateur; son
accès doit être limité à la boîte configurée dans `GRAPH_SENDER`. Le jeton est
mis en cache en mémoire jusqu’à son expiration. Les valeurs d’application et
le secret restent dans l’environnement local, jamais dans Git.

### Lancement et arrêt des services

Les commandes utiles depuis la racine du dépôt :

```powershell
docker compose ps
docker compose logs --tail=100
docker compose down
```

`docker compose down` arrête et supprime les conteneurs, mais conserve les
volumes nommés. Pour exécuter les tests d’acceptation, utiliser exclusivement
la pile et le projet Compose isolés décrits dans le README : cette suite crée
des comptes et des données, et ne doit pas viser la base de démonstration.

## Tests et vérifications

- Backend : `cd backend` puis `.\mvnw.cmd test` (Java 21 et PostgreSQL
  disponible ; les détails de configuration figurent dans le [README](../README.md)).
- Frontend : `npm.cmd --prefix frontend run lint` et
  `npm.cmd --prefix frontend run build`.
- Tests d’acceptation HTTP : `tests/mvp1.test.mjs` utilise la pile isolée
  `tests/compose.acceptance.yaml`. Ne pas exécuter les tests d’écriture sur la
  base de démonstration.
- Les tests unitaires Java se trouvent sous `backend/src/test/java/` ; les
  tests frontend et d’acceptation sont sous `tests/`.

Pour les commandes complètes de préparation et de nettoyage de la pile de
tests, consulter le [README du projet](../README.md).

## Maintenance et évolution

- Toute évolution du schéma doit être ajoutée sous la forme d’une nouvelle
  migration Flyway numérotée ; ne pas modifier une migration déjà appliquée.
- Conserver les validations à la fois dans les DTO et dans les règles métier
  lorsqu’elles protègent des invariants différents. Les contraintes SQL
  doivent continuer de protéger l’unicité et l’intégrité référentielle.
- Les données de démonstration sont activées par le profil `demo` dans Compose.
  Ne pas utiliser ce profil comme configuration de production ; définir les
  secrets et paramètres de courrier pour l’environnement cible.
- Si l’application est exposée en HTTPS, configurer `COOKIE_SECURE=true` et
  un SMTP réel. Prévoir des sauvegardes cohérentes de PostgreSQL et du volume
  d’images : les lignes de métadonnées et les fichiers doivent être conservés
  ensemble.
