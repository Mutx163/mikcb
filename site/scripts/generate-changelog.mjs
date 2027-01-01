import { readFileSync, writeFileSync } from 'node:fs';

const feed = JSON.parse(
  readFileSync(new URL('../../docs/releases/feed.json', import.meta.url), 'utf8'),
);
const output = new URL('../content/docs/guide/changelog.mdx', import.meta.url);
const dateFormat = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' });

function escapeText(text) {
  return text
    .replace(/&/g, '&amp;')
    .replace(/[\\`*_[\]#|]/g, '\\$&')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/\{/g, '&#123;')
    .replace(/\}/g, '&#125;')
    .replace(/\r?\n/g, ' ');
}

const releases = feed.releases.flatMap((release) => {
  const groups = [...new Set(release.highlights.map((item) => item.type))];
  return [
    `## v${escapeText(release.version)} ${release.prerelease ? '预发布' : '正式版'}`,
    '',
    `${dateFormat.format(new Date(release.publishedAt))} 发布。`,
    '',
    `[下载安装包](${release.downloadUrl}) · [完整发布说明](${release.releaseUrl})`,
    '',
    '**本次重点**',
    '',
    ...release.keyPoints.slice(0, 3).map((point) => `- ${escapeText(point)}`),
    '',
    ...groups.flatMap((type) => {
      const items = release.highlights.filter((item) => item.type === type);
      return [
        `### ${escapeText(type)} · ${items.length}`,
        '',
        ...items.map((item) => `- ${escapeText(item.text)}`),
        '',
      ];
    }),
  ];
});

const content = [
  '---',
  'title: 更新日志',
  'description: 最近发布的版本、更新内容与下载入口。',
  '---',
  '',
  '{/* 由 site/scripts/generate-changelog.mjs 根据 docs/releases/feed.json 自动生成，请勿手改。 */}',
  '',
  `这里列出最近 ${feed.releases.length} 个版本。全部 ${feed.releaseCount} 个版本见 [GitHub Releases](https://github.com/Mutx163/mikcb/releases)。`,
  '',
  '正式版适合日常使用，预发布用于体验新功能。安装包要求 Android 13 及以上，只提供 `arm64-v8a`。',
  '',
  ...releases,
  '## 更早版本',
  '',
  '- [全部发布记录](https://github.com/Mutx163/mikcb/releases)',
  '- [官网更新日志](https://163366.xyz/releases/)',
  '',
  '## 相关',
  '',
  '- [更新与支持](/docs/guide/about)',
  '- [故障排查](/docs/guide/troubleshooting)',
  '',
].join('\n');

writeFileSync(output, content);
console.log(`Generated changelog for ${feed.releases.length} published releases.`);
