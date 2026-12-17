import express from "express";
import fs from "fs";
import path from "path";
import { fileURLToPath } from "url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

export const getReleasesDir = () => {
  if (process.env.RELEASES_DIR) {
    return path.resolve(process.env.RELEASES_DIR);
  }
  const storageBase = process.env.STORAGE_LOCAL_PATH || path.join(__dirname, "..", "uploads");
  return path.resolve(storageBase, "releases");
};

const setNoCacheHeaders = (res) => {
  res.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, proxy-revalidate");
  res.setHeader("Pragma", "no-cache");
  res.setHeader("Expires", "0");
};

const readAppVersionsManifest = () => {
  const manifestPath = path.join(getReleasesDir(), "app-versions.json");
  if (!fs.existsSync(manifestPath)) {
    return {};
  }
  try {
    return JSON.parse(fs.readFileSync(manifestPath, "utf8"));
  } catch {
    return {};
  }
};

const applyEnvOverride = (appKey, entry = {}) => {
  const prefix = `APP_${appKey.toUpperCase().replace(/[^A-Z0-9]/g, "_")}_`;
  const envCode = process.env[`${prefix}VERSION_CODE`];
  const envName = process.env[`${prefix}VERSION_NAME`];
  const envForce = process.env[`${prefix}FORCE_UPDATE`];
  const envNotes = process.env[`${prefix}RELEASE_NOTES`];
  const envUrl = process.env[`${prefix}DOWNLOAD_URL`] || process.env[`${prefix}APK_URL`];

  return {
    ...entry,
    ...(envCode !== undefined ? { latestVersionCode: Number(envCode) } : {}),
    ...(envName !== undefined ? { latestVersionName: envName } : {}),
    ...(envForce !== undefined ? { forceUpdate: envForce === "true" } : {}),
    ...(envNotes !== undefined ? { releaseNotes: envNotes } : {}),
    ...(envUrl !== undefined ? { downloadUrl: envUrl, apkUrl: envUrl } : {}),
  };
};

export const createAppVersionRouter = () => {
  const router = express.Router();

  // GET /api/app-version.json or /app-version.json
  // Supports ?app=student|admin|student-desktop|admin-desktop&platform=android|windows|macos|linux
  router.get("/app-version.json", (req, res) => {
    setNoCacheHeaders(res);
    const manifest = readAppVersionsManifest();
    const appKey = String(req.query.app || "student").trim().toLowerCase();
    const platform = String(req.query.platform || "").trim().toLowerCase();

    let entry = manifest[appKey] || {};
    if (platform && manifest[`${appKey}-${platform}`]) {
      entry = manifest[`${appKey}-${platform}`];
    } else if (platform && entry.platforms && entry.platforms[platform]) {
      entry = { ...entry, ...entry.platforms[platform] };
    }

    const merged = applyEnvOverride(appKey, entry);
    return res.status(200).json({
      app: appKey,
      platform: platform || "android",
      latestVersionCode: Number(merged.latestVersionCode || 0),
      latestVersionName: String(merged.latestVersionName || "1.0.0"),
      forceUpdate: Boolean(merged.forceUpdate),
      releaseNotes: String(merged.releaseNotes || ""),
      apkUrl: merged.apkUrl || merged.downloadUrl || "",
      downloadUrl: merged.downloadUrl || merged.apkUrl || "",
      sha256: merged.sha256 || null,
    });
  });

  // GET /api/releases/:filename or /releases/:filename
  router.get("/releases/:filename", (req, res) => {
    setNoCacheHeaders(res);
    const safeName = path.basename(req.params.filename || "");
    if (!safeName || safeName !== req.params.filename) {
      return res.status(400).json({ success: false, message: "Invalid filename." });
    }

    const releasesDir = getReleasesDir();
    const filePath = path.resolve(releasesDir, safeName);
    if (!filePath.startsWith(releasesDir + path.sep) || !fs.existsSync(filePath)) {
      return res.status(404).json({ success: false, message: "Release artifact not found." });
    }

    if (safeName.endsWith(".apk")) {
      res.setHeader("Content-Type", "application/vnd.android.package-archive");
    } else if (safeName.endsWith(".msi")) {
      res.setHeader("Content-Type", "application/x-msi");
    } else if (safeName.endsWith(".exe")) {
      res.setHeader("Content-Type", "application/vnd.microsoft.portable-executable");
    } else if (safeName.endsWith(".dmg")) {
      res.setHeader("Content-Type", "application/x-apple-diskimage");
    } else if (safeName.endsWith(".deb")) {
      res.setHeader("Content-Type", "application/vnd.debian.binary-package");
    }

    return res.sendFile(filePath);
  });

  return router;
};

