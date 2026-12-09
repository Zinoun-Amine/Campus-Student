import { useEffect, useRef } from "react";
import { api, navigate } from "../api.js";
import { Action } from "../components.jsx";
import { Icon } from "./Icons.jsx";
import logo from "../assets/branding/campus360-logo.png";
import { revealSurface } from "./motion.js";

export function Layout({ user, path, onLogout, children }) {
  const accountMenu = useRef(null);
  const mobileNavigation = useRef(null);
  useEffect(() => {
    const content = document.getElementById("main-content");
    content?.focus({ preventScroll: true });
    const entrance = revealSurface(content);
    return () => entrance?.cancel();
  }, [path]);
  const student = user?.role === "ETUDIANT";
  const manager =
    student && user.clubs.some((c) => c.roleDansClub === "RESPONSABLE");
  const organizer = manager || user?.role === "ANNONCEUR";
  const admin = user?.role === "ADMINISTRATEUR";
  const organizing =
    organizer && (path.startsWith("/manage") || user?.role === "ANNONCEUR");
  const administering = admin && path.startsWith("/admin");
  const campusLinks = [
    ["/home", "Accueil", "home"],
    ["/events", "Événements", "calendar"],
    ["/clubs", "Clubs universitaires", "users"],
  ];
  const studentLinks = student
    ? [
        ["/profile", "Mon profil", "user"],
        ["/planning", "Mon planning", "calendar"],
        ["/registrations", "Mes inscriptions", "check"],
        ["/memberships", "Mes adhésions", "users"],
      ]
    : [];
  const organizerLinks = organizer
    ? [
        ["/manage", "Tableau de bord", "grid"],
        ["/manage/events", "Mes événements", "calendar"],
        ["/manage/events/new", "Créer un événement", "plus"],
        ...(manager ? [["/manage/members", "Adhésions et membres", "users"]] : []),
      ]
    : [];
  const adminLinks = admin
    ? [
        ["/admin/events", "Modération des événements", "shield"],
        ["/admin/clubs", "Gestion des clubs", "users"],
        ["/admin/users", "Comptes et rôles", "user"],
      ]
    : [];
  const initials = user
    ? `${user.prenom?.[0] || ""}${user.nom?.[0] || ""}`
    : "";
  function rememberPublicDetail() {
    if (/^\/(events|clubs)\/[0-9a-f-]{36}$/i.test(path)) {
      sessionStorage.setItem("campus360:returnTo", path);
    }
  }
  function closeAccountMenu(event) {
    event.currentTarget.closest("details").removeAttribute("open");
  }
  function closeMobileNavigation() {
    mobileNavigation.current?.removeAttribute("open");
  }
  function campusNavigationLinks() {
    return campusLinks.map(([href, label, icon]) => {
      const active = linkIsActive(href);
      return (
        <a
          key={href}
          href={`#${href}`}
          className={active ? "active" : ""}
          aria-current={active ? "page" : undefined}
          onClick={closeMobileNavigation}
        >
          <Icon name={icon} size={17} />
          <span>{label}</span>
        </a>
      );
    });
  }
  function linkIsActive(href) {
    return (
      href === path ||
      (href === "/home" && path === "/") ||
      (href === "/events" && path.startsWith("/events/")) ||
      (href === "/clubs" && path.startsWith("/clubs/")) ||
      (href === "/manage" && path.startsWith("/manage")) ||
      (href === "/admin/events" && path.startsWith("/admin/events"))
    );
  }
  return (
    <div
      className={`app-layout ${!user ? "guest-layout" : ""} ${organizing ? "organizer-layout" : ""} ${administering ? "admin-layout" : ""} ${path === "/home" ? "home-layout" : ""}`}
    >
      <a
        className="skip-link"
        href="#main-content"
        onClick={(e) => {
          e.preventDefault();
          document.getElementById("main-content").focus();
        }}
      >
        Aller au contenu
      </a>
      <div className="workspace">
        <header className="topbar">
          <a className="brand topbar-brand" href="#/home" aria-label="Campus360 — Accueil">
            <img src={logo} alt="" />
          </a>
          <nav className="primary-nav" aria-label="Navigation principale">
            {campusNavigationLinks()}
          </nav>
          <details
            ref={mobileNavigation}
            className="mobile-nav"
            onKeyDown={(e) => {
              if (e.key === "Escape") {
                e.currentTarget.removeAttribute("open");
                e.currentTarget.querySelector("summary").focus();
              }
            }}
          >
            <summary
              aria-label="Ouvrir la navigation"
              onClick={() => accountMenu.current?.removeAttribute("open")}
            >
              <Icon name="menu" size={18} />
              <span>Menu</span>
            </summary>
            <nav className="mobile-nav-popover" aria-label="Navigation principale">
              {campusNavigationLinks()}
              {!user && (
                <a
                  href="#/register"
                  onClick={(event) => {
                    rememberPublicDetail();
                    closeMobileNavigation(event);
                  }}
                >
                  Créer un compte
                </a>
              )}
            </nav>
          </details>
          {user ? (
            <details
              ref={accountMenu}
              className="account-menu"
              onKeyDown={(e) => {
                if (e.key === "Escape") {
                  e.currentTarget.removeAttribute("open");
                  e.currentTarget.querySelector("summary").focus();
                }
              }}
            >
              <summary
                aria-label={`Profil de ${user.prenom} ${user.nom}`}
                onClick={() => mobileNavigation.current?.removeAttribute("open")}
              >
                <span className="avatar">
                  {user.profile?.photoProfil ? (
                    <img src={user.profile.photoProfil} alt="" />
                  ) : (
                    initials
                  )}
                </span>
                <span className="profile-label">Profil</span>
                <span className="profile-caret" aria-hidden="true">⌄</span>
              </summary>
              <div className="account-popover">
                <strong>
                  {user.prenom} {user.nom}
                </strong>
                <small>{user.email}</small>
                {studentLinks.length > 0 && (
                  <nav className="account-links" aria-label="Espace étudiant">
                    <strong className="account-section-title">Mon espace étudiant</strong>
                    {studentLinks.map(([href, label, icon]) => (
                      <a
                        key={href}
                        href={`#${href}`}
                        className={linkIsActive(href) ? "active" : ""}
                        aria-current={linkIsActive(href) ? "page" : undefined}
                        onClick={closeAccountMenu}
                      >
                        <Icon name={icon} size={17} />
                        {label}
                      </a>
                    ))}
                  </nav>
                )}
                {organizerLinks.length > 0 && (
                  <nav className="account-links" aria-label="Espace organisateur">
                    <strong className="account-section-title">Espace organisateur</strong>
                    {organizerLinks.map(([href, label, icon]) => (
                      <a
                        key={href}
                        href={`#${href}`}
                        className={linkIsActive(href) ? "active" : ""}
                        aria-current={linkIsActive(href) ? "page" : undefined}
                        onClick={closeAccountMenu}
                      >
                        <Icon name={icon} size={17} />
                        {label}
                      </a>
                    ))}
                  </nav>
                )}
                {adminLinks.length > 0 && (
                  <nav className="account-links" aria-label="Administration">
                    <strong className="account-section-title">Administration</strong>
                    {adminLinks.map(([href, label, icon]) => (
                      <a
                        key={href}
                        href={`#${href}`}
                        className={linkIsActive(href) ? "active" : ""}
                        aria-current={linkIsActive(href) ? "page" : undefined}
                        onClick={closeAccountMenu}
                      >
                        <Icon name={icon} size={17} />
                        {label}
                      </a>
                    ))}
                  </nav>
                )}
                <Action
                  onClick={async () => {
                    await api("/auth/session", { method: "DELETE" });
                    onLogout();
                    navigate("/home");
                  }}
                >
                  <Icon name="logout" size={16} /> Se déconnecter
                </Action>
              </div>
            </details>
          ) : (
            <nav className="guest-actions" aria-label="Accès au compte">
              <a className="button primary login-link" href="#/login" onClick={rememberPublicDetail}>
                Se connecter
              </a>
              <a className="button register-link" href="#/register" onClick={rememberPublicDetail}>
                Créer un compte
              </a>
            </nav>
          )}
        </header>
        <main id="main-content" data-page={path} tabIndex={-1}>
          {children}
        </main>
      </div>
    </div>
  );
}
