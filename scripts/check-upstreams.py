#!/usr/bin/env python3
"""Check upstream updates from SysAdminDoc for Ruslin-Patch-App.

Compares local versions declared in Ruslin-Patch-App (apps/*/patches-bundle.json)
against the latest upstream releases on GitHub (https://github.com/SysAdminDoc).
Lists all intermediate and latest releases with changelogs and target app versions.
"""

import argparse
import datetime
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

DEFAULT_WORKSPACE = Path(__file__).resolve().parents[1]

# Mapping between Ruslin app directory and upstream SysAdminDoc repository
UPSTREAM_MAP = {
    'facebook': {
        'name': 'Facebook',
        'repo': 'HushFacebook',
        'icon': '📘',
        'bundle_file': 'apps/facebook/patches-bundle.json',
        'fallback_version': '0.18.0',
    },
    'instagram': {
        'name': 'Instagram',
        'repo': 'HushGram',
        'icon': '📸',
        'bundle_file': 'apps/instagram/patches-bundle.json',
        'fallback_version': '0.0.17',
    },
    'messenger': {
        'name': 'Messenger',
        'repo': 'HushMessenger',
        'icon': '💬',
        'bundle_file': 'apps/messenger/patches-bundle.json',
        'fallback_version': '0.27.0',
    },
    'telegram': {
        'name': 'Telegram',
        'repo': 'HushTelegram',
        'icon': '✈️',
        'bundle_file': 'apps/telegram/patches-bundle.json',
        'fallback_version': '0.0.21',
    },
    'tiktok': {
        'name': 'TikTok',
        'repo': 'HushFeed',
        'icon': '🎵',
        'bundle_file': 'apps/tiktok/patches-bundle.json',
        'fallback_version': '0.75.0',
    },
}

OTHER_SYSADMINDOC_REPOS = {
    'threads': {'name': 'Threads', 'repo': 'HushThreads', 'icon': '🧵'},
    'pinterest': {'name': 'Pinterest', 'repo': 'HushPinterest', 'icon': '📌'},
    'tumblr': {'name': 'Tumblr', 'repo': 'HushTumblr', 'icon': '🪵'},
}


def parse_semver(ver_str: str):
    """Normalize version string into comparable tuple."""
    if not ver_str:
        return (0, 0, 0)
    cleaned = re.sub(r'^[vV]', '', ver_str.strip())
    parts = []
    for chunk in re.split(r'[-.+_]', cleaned):
        if chunk.isdigit():
            parts.append(int(chunk))
        elif chunk:
            parts.append(chunk)
    return tuple(parts)


def get_local_version(workspace: Path, app_key: str) -> str:
    """Read local version from patches-bundle.json."""
    info = UPSTREAM_MAP.get(app_key)
    if not info:
        return ''
    bundle_path = workspace / info['bundle_file']
    if bundle_path.exists():
        try:
            with open(bundle_path, 'r', encoding='utf-8') as f:
                data = json.load(f)
                return data.get('version', info['fallback_version'])
        except Exception:
            pass
    return info['fallback_version']


def fetch_github_releases(repo: str, per_page: int = 15):
    """Fetch releases from GitHub API."""
    url = f'https://api.github.com/repos/SysAdminDoc/{repo}/releases?per_page={per_page}'
    headers = {
        'User-Agent': 'Ruslin-Update-Checker/1.0',
        'Accept': 'application/vnd.github.v3+json',
    }
    token = os.environ.get('GITHUB_TOKEN') or os.environ.get('GH_TOKEN')
    if token:
        headers['Authorization'] = f'Bearer {token}'

    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return json.loads(resp.read().decode('utf-8'))
    except urllib.error.HTTPError as e:
        if e.code == 403:
            sys.stderr.write(
                f"[Cảnh báo] GitHub API Rate Limit khi kiểm tra {repo}. Chi tiết: {e}\n"
            )
        else:
            sys.stderr.write(f"[Lỗi] HTTP {e.code} khi truy vấn {repo}: {e}\n")
        return []
    except Exception as e:
        sys.stderr.write(f"[Lỗi] Không thể kết nối GitHub ({repo}): {e}\n")
        return []


def extract_target_app(body: str) -> str:
    """Extract target app version from release notes body."""
    if not body:
        return 'N/A'
    patterns = [
        r'(?:targets|for|patches|moves to|stays on)\s+([A-Za-z0-9.]+\s+[0-9]+(?:\.[0-9]+)+[a-zA-Z0-9._-]*)',
        r'([A-Za-z0-9.]+\s+[0-9]+(?:\.[0-9]+)+[a-zA-Z0-9._-]*)',
    ]
    for p in patterns:
        match = re.search(p, body[:500], re.IGNORECASE)
        if match:
            candidate = match.group(1).strip()
            # Basic sanity check
            if any(char.isdigit() for char in candidate) and len(candidate) > 4:
                return candidate
    return 'N/A'


def parse_highlights(body: str, max_items: int = 5):
    """Extract bullet points or summary highlights from release notes."""
    if not body:
        return []
    lines = [l.strip() for l in body.splitlines() if l.strip()]
    bullets = []

    # First look for bullet points
    for line in lines:
        if line.startswith(('-', '*', '•')):
            cleaned = line.lstrip('-*• \t')
            if cleaned and not cleaned.startswith('#'):
                bullets.append(cleaned)
        elif '###' in line or '##' in line:
            continue

    if not bullets and lines:
        # If no bullet format, take leading summary lines
        for line in lines[:max_items]:
            if not line.startswith('#'):
                bullets.append(line)

    return bullets[:max_items]


def check_app_updates(workspace: Path, app_key: str):
    """Check updates for a single app in Ruslin-Patch-App."""
    app_info = UPSTREAM_MAP[app_key]
    local_ver = get_local_version(workspace, app_key)
    local_semver = parse_semver(local_ver)
    releases = fetch_github_releases(app_info['repo'])

    new_releases = []
    latest_release = None

    if releases:
        latest_release = releases[0]
        for rel in releases:
            rel_tag = rel.get('tag_name', '')
            rel_semver = parse_semver(rel_tag)
            # If newer than local version
            if rel_semver > local_semver:
                new_releases.append(rel)
            elif rel_semver == local_semver:
                break

    return {
        'app_key': app_key,
        'app_name': app_info['name'],
        'icon': app_info['icon'],
        'repo': app_info['repo'],
        'repo_url': f"https://github.com/SysAdminDoc/{app_info['repo']}",
        'local_version': local_ver,
        'latest_version': latest_release.get('tag_name', 'N/A') if latest_release else 'N/A',
        'has_update': len(new_releases) > 0,
        'update_count': len(new_releases),
        'new_releases': new_releases,
        'latest_release_data': latest_release,
    }


def format_date(iso_str: str) -> str:
    """Format ISO date string to YYYY-MM-DD."""
    if not iso_str:
        return ''
    try:
        dt = datetime.datetime.fromisoformat(iso_str.replace('Z', '+00:00'))
        return dt.strftime('%d/%m/%Y')
    except Exception:
        return iso_str[:10]


def render_markdown_report(results: list, include_other: bool = False) -> str:
    """Render a comprehensive markdown report."""
    md = []
    md.append("# 🚀 Báo Cáo Kiểm Tra Cập Nhật Upstream (SysAdminDoc)\n")
    md.append(f"*Thời gian kiểm tra: {datetime.datetime.now().strftime('%H:%M:%S ngày %d/%m/%Y')}*\n")

    # Summary table
    md.append("## 📊 Tổng quan trạng thái các ứng dụng\n")
    md.append("| Ứng dụng | Bản Local | Upstream Mới Nhất | Số bản mới | App Mục Tiêu | Trạng thái |")
    md.append("| :--- | :---: | :---: | :---: | :--- | :---: |")

    updates_found = 0
    for r in results:
        status_icon = "🔔 **Có bản mới**" if r['has_update'] else "✅ Đã mới nhất"
        if r['has_update']:
            updates_found += 1
        target_app = 'N/A'
        if r['latest_release_data']:
            target_app = extract_target_app(r['latest_release_data'].get('body', ''))

        md.append(
            f"| {r['icon']} **{r['app_name']}** | `{r['local_version']}` | `{r['latest_version']}` | "
            f"**{r['update_count']}** | `{target_app}` | {status_icon} |"
        )

    md.append("\n---\n")

    if updates_found == 0:
        md.append("🎉 **Tất cả các ứng dụng trong Ruslin Patch App đều đang ở phiên bản mới nhất từ SysAdminDoc!**\n")
    else:
        md.append(f"⚠️ Phát hiện **{updates_found}** ứng dụng có bản cập nhật mới từ upstream `SysAdminDoc`.\n")

    # Detailed section for each app
    for r in results:
        md.append(f"## {r['icon']} {r['app_name']} (`{r['repo']}`)\n")
        md.append(f"- **Mã nguồn gốc**: [{r['repo_url']}]({r['repo_url']})")
        md.append(f"- **Bản Local hiện tại**: `{r['local_version']}`")
        md.append(f"- **Bản Upstream mới nhất**: `{r['latest_version']}`\n")

        if not r['has_update']:
            md.append("✅ *Ứng dụng này đã đồng bộ hoàn toàn với bản phát hành mới nhất.*")
            if r['latest_release_data']:
                rel = r['latest_release_data']
                pub_date = format_date(rel.get('published_at', ''))
                target = extract_target_app(rel.get('body', ''))
                md.append(f"\n> **Bản hiện tại ({rel.get('tag_name')})** - Ngày phát hành: {pub_date} | Target: `{target}`\n")
            md.append("\n")
            continue

        md.append(f"### 📋 Chi tiết các bản cập nhật mới ({r['update_count']} phiên bản):\n")

        for idx, rel in enumerate(r['new_releases'], 1):
            tag = rel.get('tag_name', '')
            name = rel.get('name', tag)
            pub_date = format_date(rel.get('published_at', ''))
            html_url = rel.get('html_url', '')
            body = rel.get('body', '')
            target = extract_target_app(body)
            bullets = parse_highlights(body, max_items=6)

            # Find mpp asset download link if any
            mpp_asset = None
            for asset in rel.get('assets', []):
                if asset.get('name', '').endswith('.mpp'):
                    mpp_asset = asset
                    break

            md.append(f"#### {idx}. [{tag} - {name}]({html_url}) *(Phát hành: {pub_date})*")
            md.append(f"- **Phiên bản ứng dụng mục tiêu**: `{target}`")
            if mpp_asset:
                md.append(f"- **File Bundle .mpp**: [{mpp_asset['name']}]({mpp_asset['browser_download_url']}) ({mpp_asset.get('size', 0) // 1024} KB)")

            md.append("- **Các tính năng mới & thay đổi nổi bật**:")
            if bullets:
                for b in bullets:
                    # Clean up refs
                    clean_b = re.sub(r'\(?(?:Refs\s+|#)[0-9]+\)?', '', b).strip()
                    md.append(f"  - {clean_b}")
            else:
                md.append("  - *Xem chi tiết trên release page.*")
            md.append("")

        md.append("---\n")

    return "\n".join(md)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        '--workspace',
        type=Path,
        default=DEFAULT_WORKSPACE,
        help='Đường dẫn thư mục Ruslin-Patch-App (mặc định: auto detect)',
    )
    parser.add_argument(
        '--app',
        choices=list(UPSTREAM_MAP.keys()),
        help='Chỉ kiểm tra một ứng dụng cụ thể (facebook, instagram, messenger, telegram)',
    )
    parser.add_argument(
        '--json',
        action='store_true',
        help='Xuất dữ liệu dưới định dạng JSON thay vì Markdown',
    )
    parser.add_argument(
        '--all',
        action='store_true',
        help='Kiểm tra thêm cả các ứng dụng khác của SysAdminDoc (Threads, Pinterest, Feed, Tumblr)',
    )

    args = parser.parse_args()

    apps_to_check = [args.app] if args.app else list(UPSTREAM_MAP.keys())
    results = []

    for app_key in apps_to_check:
        res = check_app_updates(args.workspace, app_key)
        results.append(res)

    if args.json:
        # Serialize to json
        print(json.dumps(results, indent=2, ensure_ascii=False))
    else:
        print(render_markdown_report(results, include_other=args.all))


if __name__ == '__main__':
    main()
