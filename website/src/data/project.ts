import data from './project.json' with { type: 'json' };

export interface AddonApi {
  version: string;
  hardenReferenceSnapshot?: boolean;
  packages: string[];
  verifier: string;
  artifacts: Record<string, { file: string; sha256: string }>;
  references: {
    id: string;
    title: string;
    artifact: string;
    packages: string[];
    javadocTask: string;
    referenceDirectory: string;
  }[];
}
export interface Release {
  version: string;
  tag: string;
  commit: string;
  documentationCommit?: string;
  recordsCommit?: string;
  compatibilityNote?: string;
  channel: string;
  date: string;
  requirements: Record<string, string>;
  optionalRequirements: Record<string, string>;
  downloads: {
    jar: string;
    checksums: string;
    [asset: string]: string | undefined;
  };
  bundles?: Record<
    string,
    { file: string; sha256: string; files: Record<string, string> }
  >;
  guides: {
    source: string;
    slug: string;
    title: string;
    description: string;
    stopBefore?: string;
  }[];
  extraSources?: string[];
  api: AddonApi | null;
}
export const project = data as Omit<typeof data, 'releases' | 'modrinthUrl'> & {
  releases: Release[];
  modrinthUrl: string | null;
};
export const currentRelease = project.releases.find(
  (r) => r.version === project.currentRelease,
)!;
export const docsHref = (version = currentRelease.version) =>
  `/docs/${version}/`;
export const releaseHref = (release = currentRelease) =>
  `${project.repository}/releases/tag/${release.tag}`;
export const assetHref = (asset: string, release = currentRelease) => {
  const filename = release.downloads[asset];
  if (!filename)
    throw new Error(`Unknown download ${asset} for ${release.version}`);
  return `${project.repository}/releases/download/${release.tag}/${filename}`;
};
export const downloadHref = () => project.modrinthUrl ?? assetHref('jar');
export const sourceHref = (path: string, release = currentRelease) =>
  `${project.repository}/blob/${path.startsWith('docs/') ? (release.documentationCommit ?? release.commit) : release.commit}/${path}`;
