// Files and terminals of the guest. The page that runs it answers on a
// BroadcastChannel (serveEditor() in the page's index.html): {id, op, args} gets {id, result}
// or {id, error}, and a terminal's output comes as {term, data} or {term, exit}.
const vscode = require("vscode");

exports.activate = (context) => {
  const channel = new BroadcastChannel("meta-unkernel:" + (vscode.workspace.workspaceFolders?.[0]?.uri.authority ?? ""));
  const waiting = new Map(), terms = new Map();
  let last = 0;
  // Several windows share the channel.
  const me = crypto.randomUUID();
  channel.onmessage = ({ data: m }) => {
    if (m.to !== me) return;
    if (m.term !== undefined) return terms.get(m.term)?.(m);
    const w = waiting.get(m.id);
    waiting.delete(m.id);
    if (w) m.error ? w.reject(Object.assign(new Error(m.error), { code: m.code })) : w.resolve(m.result);
  };
  const call = (op, ...args) => new Promise((resolve, reject) => {
    waiting.set(++last, { resolve, reject });
    channel.postMessage({ from: me, id: last, op, args });
  });

  const changed = new vscode.EventEmitter(), { FileType, FileSystemError, FileChangeType } = vscode;
  const type = (mode) => ({ 0o040000: FileType.Directory, 0o100000: FileType.File })[mode & 0o170000] ?? FileType.Unknown;
  const file = (op, uri, ...args) => call(op, uri.path, ...args).catch((e) => {
    throw e.code === "ENOENT" ? FileSystemError.FileNotFound(uri) : e.code === "EEXIST" ? FileSystemError.FileExists(uri)
      : e.code === "EACCES" ? FileSystemError.NoPermissions(uri) : new FileSystemError(e.message);
  });
  const tell = (kind, ...uris) => changed.fire(uris.map((uri) => ({ type: kind, uri })));
  context.subscriptions.push(vscode.workspace.registerFileSystemProvider("guest", {
    onDidChangeFile: changed.event,
    // shortcut: what programs in the guest change shows after a refresh; inotify through a program there if that is not enough.
    watch: () => new vscode.Disposable(() => {}),
    async stat(uri) {
      const s = await file("stat", uri);
      return { type: type(s.mode), size: s.size, mtime: s.mtime, ctime: s.mtime };
    },
    readDirectory: async (uri) => (await file("list", uri)).map((e) => [e.name, type(e.mode)]),
    readFile: (uri) => file("read", uri),
    async writeFile(uri, bytes, { create, overwrite }) {
      const there = await file("stat", uri).then(() => true, () => false);
      if (!there && !create) throw FileSystemError.FileNotFound(uri);
      if (there && create && !overwrite) throw FileSystemError.FileExists(uri);
      await file("write", uri, bytes);
      tell(there ? FileChangeType.Changed : FileChangeType.Created, uri);
    },
    async createDirectory(uri) { await file("mkdir", uri); tell(FileChangeType.Created, uri); },
    async delete(uri, { recursive }) { await file("remove", uri, recursive); tell(FileChangeType.Deleted, uri); },
    async rename(from, to, { overwrite }) {
      if (!overwrite && await file("stat", to).then(() => true, () => false)) throw FileSystemError.FileExists(to);
      await file("move", from, to.path);
      tell(FileChangeType.Deleted, from);
      tell(FileChangeType.Created, to);
    },
  }, { isCaseSensitive: true }));

  // `start`: a command to begin with.
  const shell = (name = "Guest", start) => {
    const out = new vscode.EventEmitter(), end = new vscode.EventEmitter(), term = crypto.randomUUID();
    const utf8 = new TextDecoder();
    return {
      name,
      pty: {
        onDidWrite: out.event,
        onDidClose: end.event,
        open(size) {
          terms.set(term, (m) => {
            if (m.data) return out.fire(utf8.decode(m.data, { stream: true }));
            terms.delete(term);
            end.fire(m.exit);
          });
          call("spawn", term, vscode.workspace.workspaceFolders?.[0]?.uri.path, size?.columns ?? 80, size?.rows ?? 24)
            .then(() => start && call("input", term, start + "\r"))
            .catch((e) => { out.fire(e.message + "\r\n"); end.fire(1); });
        },
        close() { terms.delete(term); call("close", term); },
        handleInput(data) { call("input", term, data); },
        setDimensions({ columns, rows }) { call("resize", term, columns, rows); },
      },
    };
  };
  context.subscriptions.push(
    vscode.window.registerTerminalProfileProvider("guest.shell", { provideTerminalProfile: () => new vscode.TerminalProfile(shell()) }),
    // VS Code's own command makes one, but leaves the panel closed.
    vscode.window.onDidOpenTerminal((t) => t.show()),
    vscode.commands.registerCommand("guest.terminal", () => vscode.window.createTerminal(shell()).show()));

  // An image that builds images (yocto-dev): a button for it, and its example to begin with.
  const guest = (path) => vscode.workspace.workspaceFolders?.[0]?.uri.with({ path });
  let build;
  context.subscriptions.push(
    vscode.window.onDidCloseTerminal((t) => { if (t === build) build = undefined; }),
    vscode.commands.registerCommand("guest.build", async () => {
      await vscode.workspace.saveAll();
      if (build) build.sendText("yocto-build");
      else build = vscode.window.createTerminal(shell("yocto-build", "yocto-build"));
      build.show();
    }));
  if (guest("/")) call("stat", "/usr/bin/yocto-build").then(async () => {
    vscode.commands.executeCommand("setContext", "guest.builds", true);
    const button = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, 1000);
    Object.assign(button, { text: "$(play) yocto-build", tooltip: "Save all and build the image in the terminal", command: "guest.build" });
    button.show();
    context.subscriptions.push(button);
    if (!vscode.window.activeTextEditor) await vscode.window.showTextDocument(guest("/home/user/meta-hello/recipes-hello/hello/files/hello.c"));
  }).catch(() => {}); // another image
};
