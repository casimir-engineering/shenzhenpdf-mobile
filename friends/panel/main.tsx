// The Friends page ShenzhenPDF shows (full screen or as a side panel): Shenzhen 3D's panel (apps/3d/src/friends,
// unchanged) on the whole page, or with #settings, Friends' part of Settings. The app drives it through
// window.szfHost: open a conversation (a notification's tap), hold files for a friend chosen next (Send to a friend),
// the documents `#` offers in a conversation (open tabs, then recent documents), and the system Back button.
import { call } from "./bridge-android";
import { lazy, StrictMode, Suspense, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { friendsBridge } from "@friends/bridge";
import type { Outgoing } from "@friends/ListPage";
import { AttachRefused, type OutgoingFile } from "@friends/drops";
import type { AttachItem, AttachSource } from "@friends/Composer";
import { pendingLink, pendingOpen, pendingShare, useFriendsStatus } from "@friends/status";
import "./host.css";

const FriendsPanel = lazy(() => import("@friends/FriendsPanel"));
const FriendsSettings = lazy(() =>
  import("@friends/FriendsPanel").then((module) => ({ default: module.FriendsSettings })),
);

declare global {
  interface Window {
    szfHost?: {
      open(conversationId: string | null): void;
      send(files: OutgoingFile[]): void;
      link(payload: string): void;
      /** "close" when the list is showing (the app leaves Friends), else "pop" after going back one page. */
      back(): string;
      theme(dark: boolean): void;
      /** The documents `#` offers, as the app lists them (open tabs first, the front one marked). */
      attachables(items: Attachable[]): void;
    };
  }
}

type Attachable = { key: string; title: string; detail: string; kind_label: string; badge?: string };
let attachables: Attachable[] = [];

const fold = (text: string) =>
  text
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .toLowerCase();

// As ShenzhenPDF on the Mac offers its open and Collection documents (SPDFMacFriendsAttachItems): the app stages a
// private copy of the chosen document when it is chosen; nothing is sent until Send.
const attach: AttachSource = {
  empty: "No open or recent document has that name",
  items(query: string): AttachItem[] {
    const wanted = fold(query.trim());
    return attachables
      .filter((a) => !wanted || fold(a.title).includes(wanted) || fold(a.kind_label).includes(wanted))
      .slice(0, 12)
      .map((a) => ({
        title: a.title,
        detail: a.detail,
        kind_label: a.kind_label,
        badge: a.badge,
        async file() {
          try {
            return await call<OutgoingFile>("attachDocument", { key: a.key });
          } catch (e) {
            throw new AttachRefused(e instanceof Error ? e.message : `${a.title} can't be attached.`);
          }
        },
      }));
  },
};

window.szfHost = {
  attachables(items) {
    attachables = Array.isArray(items) ? items : [];
  },
  open: (conversationId) => pendingOpen.request({ conversation_id: conversationId }),
  send: (files) => pendingShare.request({ files, names: files.map((file) => file.display_name) }),
  link: (payload) => pendingLink.request(payload),
  back() {
    const panel = document.querySelector('[data-szfriends="dropdown"]');
    const dialog = document.querySelector(".szf-confirm, [role='alertdialog']");
    if (dialog) {
      window.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape" }));
      return "pop";
    }
    if (!panel || panel.querySelector(".szf-list-page")) return "close";
    window.dispatchEvent(new KeyboardEvent("keydown", { key: "[", ctrlKey: true }));
    return "pop";
  },
  theme(dark) {
    if (dark) delete document.documentElement.dataset.theme;
    else document.documentElement.dataset.theme = "light";
  },
};

function Panel() {
  const status = useFriendsStatus();
  const bridge = friendsBridge();
  const [outgoing, setOutgoing] = useState<Outgoing | null>(null);
  const [link, setLink] = useState<string | null>(null);
  const [openAt, setOpenAt] = useState<{ conversation_id: string | null } | null>(null);
  useEffect(() => pendingShare.listen(setOutgoing), []);
  useEffect(() => pendingLink.listen(setLink), []);
  useEffect(
    () =>
      pendingOpen.listen((target) => {
        setOutgoing(null);
        setOpenAt(target);
      }),
    [],
  );
  // Files another app sent with "Send to a friend" in the system's share sheet: choose who receives them.
  const sharing = Boolean(bridge?.sharedFiles && status?.available && status.enabled);
  useEffect(() => {
    if (!sharing || !bridge?.sharedFiles) return;
    const take = bridge.sharedFiles;
    let looking = false;
    const look = async () => {
      if (looking || document.visibilityState !== "visible") return;
      looking = true;
      try {
        const files = await take();
        if (files.length) setOutgoing({ files, names: files.map((file) => file.display_name) });
      } catch {
        // Nothing shared could be read: nothing to send.
      } finally {
        looking = false;
      }
    };
    void look();
    document.addEventListener("visibilitychange", look);
    return () => document.removeEventListener("visibilitychange", look);
  }, [sharing, bridge]);
  if (!bridge || !status) return null;
  if (!status.available) return <p className="szf-host-note">Friends can't run on this device.</p>;
  return (
    <Suspense fallback={null}>
      <FriendsPanel
        bridge={bridge}
        status={status}
        outgoing={outgoing}
        link={link}
        openAt={openAt}
        onOpenAtDone={() => setOpenAt(null)}
        attach={attach}
        onClose={() => {}}
        onOutgoingDone={() => setOutgoing(null)}
        onLinkDone={() => setLink(null)}
      />
    </Suspense>
  );
}

function Settings() {
  const status = useFriendsStatus();
  const bridge = friendsBridge();
  if (!bridge || !status?.available) return null;
  return (
    <Suspense fallback={null}>
      <FriendsSettings bridge={bridge} status={status} onEnabled={() => {}} />
    </Suspense>
  );
}

createRoot(document.getElementById("root")!).render(
  <StrictMode>{location.hash === "#settings" ? <Settings /> : <Panel />}</StrictMode>,
);
