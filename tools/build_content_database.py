"""Build and verify the bundled SQLite content database from maintained JSON.

Python 3.10+ standard library only. This script never downloads content.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import sqlite3
import tempfile
import os
from game_content import generate as generate_games
from flying_content import generate as generate_flying,write_assets as write_flying_assets

ROOT = Path(__file__).resolve().parents[1]
SOURCE_FILES = ('catalog.json', 'poets.json', 'theme-labels.json', 'provenance.json', 'game-rules.json',
                'text-review-corrections.json')
REQUIRED_THEMES = ('山水田园', '四季风物', '思乡', '送别', '边塞', '咏物', '怀古')
STAGES = ('小学', '初中', '高中')


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(',', ':'), sort_keys=True)


def build(source: Path, output: Path, report_path: Path):
    raw = {name: (source / name).read_bytes() for name in SOURCE_FILES}
    docs = {name: json.loads(value) for name, value in raw.items()}
    digest = hashlib.sha256()
    for name in SOURCE_FILES:
        digest.update(name.encode() + b'\0' + raw[name] + b'\0')
    # A builder/schema change can alter categories without changing source JSON.
    for name in ('data/schema.sql', 'tools/build_content_database.py', 'tools/game_content.py', 'tools/flying_content.py'):
        digest.update(name.encode() + b'\0' + (ROOT / name).read_bytes() + b'\0')
    fingerprint = digest.hexdigest()
    works = docs['catalog.json']['works']
    corrections = {row['work_id']: row for row in docs['text-review-corrections.json']['changes']}
    work_lookup = {work['work_id']: work for work in works}
    for work_id, review in corrections.items():
        if work_id not in work_lookup or not review['sources']:
            raise ValueError(f'Invalid text review reference: {work_id}')
        body = '\n'.join(work_lookup[work_id]['paragraphs'])
        for change in review['changes']:
            if body.count(change['after']) < change['occurrences']:
                raise ValueError(f'Reviewed text is missing: {work_id} {change["after"]}')
    poets = docs['poets.json']['poets']
    flying_index,flying_tracks=generate_flying(works,poets,docs['game-rules.json'])
    labels = docs['theme-labels.json']['assignments']
    themes = tuple(docs['catalog.json']['statistics']['theme_counts'])
    origins = docs['provenance.json']['records']
    ids = [w['work_id'] for w in works]
    if len(ids) != len(set(ids)):
        raise ValueError('Duplicate work IDs')
    if not set(REQUIRED_THEMES).issubset(themes) or set(themes) != {a['theme'] for a in labels}:
        raise ValueError('Missing or unexpected theme assignments')
    label_pairs = {(a['work_id'], a['theme']) for a in labels}
    work_pairs = {(w['work_id'], t) for w in works for t in w['themes']}
    if label_pairs != work_pairs:
        raise ValueError('Theme assignments and catalog disagree')
    if any(wid not in ids or theme not in themes for wid, theme in label_pairs):
        raise ValueError('Unknown theme or work reference')

    output.parent.mkdir(parents=True, exist_ok=True)
    handle, temporary = tempfile.mkstemp(prefix='poetry-content-', suffix='.db', dir=output.parent)
    os.close(handle)
    temporary = Path(temporary)
    db = sqlite3.connect(temporary)
    try:
        db.executescript((ROOT / 'data/schema.sql').read_text(encoding='utf-8'))
        positions = {wid: i for i, wid in enumerate(ids)}
        category_rows = []
        links = set()
        for w in works:
            if (not w['title'].strip() or not w['paragraphs']
                    or not all(isinstance(p, str) for p in w['paragraphs'])
                    or not ''.join(w['paragraphs']).strip()):
                raise ValueError(f"Missing title or text: {w['work_id']}")
            if set(w['stages']) - set(STAGES):
                raise ValueError(f"Unknown school stage: {w['work_id']}")
            provenance = []
            for ref in w['source_records']:
                origin_id = f"{ref['file']}:{ref['record_index']}"
                if origin_id not in origins:
                    raise ValueError(f'Missing provenance: {origin_id}')
                provenance.append(origins[origin_id])
            if w['work_id'] in corrections:
                provenance.append({'text_review': corrections[w['work_id']],
                                   'review_scope': 'specified_phrases_only'})
            db.execute('INSERT INTO works VALUES (?,?,?,?,?,?)', (
                w['work_id'], w['title'], w['author'], '\n'.join(w['paragraphs']),
                w['review_status'], compact(provenance)))

        for i, name in enumerate(STAGES):
            category_id = f'stage:{i}'
            category_rows.append((category_id, name, 'stage', i))
            links.update((w['work_id'], category_id, positions[w['work_id']]) for w in works if name in w['stages'])
        category_rows.append(('stage:extra', '课外名篇', 'stage', 3))
        links.update((w['work_id'], 'stage:extra', positions[w['work_id']]) for w in works if not w['stages'])
        category_rows.append(('stage:all', '全部作品', 'stage', 4))
        links.update((w['work_id'], 'stage:all', positions[w['work_id']]) for w in works)
        for i, name in enumerate(themes):
            category_id = f'theme:{i}'
            category_rows.append((category_id, name, 'theme', i))
            links.update((w['work_id'], category_id, positions[w['work_id']]) for w in works if name in w['themes'])
        lookup = {w['work_id']: w for w in works}
        for poet in poets:
            seen = set()
            for item in poet['works']:
                wid = item['work_id']
                if wid in seen or wid not in lookup or lookup[wid]['author'] != poet['author']:
                    raise ValueError(f"Invalid poet entry: {poet['author']} / {wid}")
                seen.add(wid)
            if len(seen) != poet['count']:
                raise ValueError('Poet count mismatch')
        # Featured selections are a curation aid, never a visibility allowlist.
        # Every source attribution, including anonymous/unknown labels, has an entry.
        author_order = list(dict.fromkeys([p['author'] for p in poets] + ['张若虚'] + [w['author'] for w in works]))
        author_rows = []
        for author in author_order:
            members = [w for w in works if w['author'] == author]
            if not members:
                continue
            category_id = 'poet:' + hashlib.sha256(author.encode('utf-8')).hexdigest()[:16]
            display_name = author or '作者待核'
            category_rows.append((category_id, display_name, 'poet', len(author_rows)))
            for w in members:
                links.add((w['work_id'], category_id, positions[w['work_id']]))
            author_rows.append({'id': category_id, 'name': display_name, 'source_attribution': author,
                                'count': len(members), 'work_ids': [w['work_id'] for w in members]})
        covered = {wid for row in author_rows for wid in row['work_ids']}
        if covered != set(ids):
            raise ValueError('Some works are missing from the author directory')
        game_categories, questions, game_links, game_counts = generate_games(works, poets, docs['game-rules.json'])
        category_rows.extend(game_categories)
        links.update((wid, category, positions[wid]) for wid, category in game_links)
        db.executemany('INSERT INTO categories VALUES (?,?,?,?)', category_rows)
        db.executemany('INSERT INTO work_categories VALUES (?,?,?)', sorted(links))
        db.executemany('INSERT INTO game_questions VALUES (?,?,?,?,?,?,?)', [
            (q['id'], q['category_id'], q['work_id'], q['prompt'], q['answer'], compact(q['choices']), q['explanation']) for q in questions])
        metadata = {
            'schema_version': '2', 'dataset_sha256': fingerprint,
            'review_status': 'research_candidates_not_release_ready',
            'work_count': str(len(works)),
        }
        db.executemany('INSERT INTO dataset_metadata VALUES (?,?)', sorted(metadata.items()))
        db.commit()
        if db.execute('PRAGMA integrity_check').fetchone()[0] != 'ok' or db.execute('PRAGMA foreign_key_check').fetchall():
            raise ValueError('SQLite integrity or foreign key check failed')
        schema_path = ROOT / 'app/schemas/com.chinesepoetry.tv.data.PoetryDatabase/2.json'
        room_checked = schema_path.exists()
        if room_checked:
            room = json.loads(schema_path.read_text(encoding='utf-8'))['database']
            with sqlite3.connect(':memory:') as contract:
                for entity in room['entities']:
                    name = entity['tableName']
                    contract.execute(entity['createSql'].replace('${TABLE_NAME}', name))
                    for index in entity['indices']:
                        contract.execute(index['createSql'].replace('${TABLE_NAME}', name))
                    if db.execute(f'PRAGMA table_info({name})').fetchall() != contract.execute(f'PRAGMA table_info({name})').fetchall():
                        raise ValueError(f'Room column contract mismatch: {name}')
                    actual_fk = sorted(row[2:] for row in db.execute(f'PRAGMA foreign_key_list({name})'))
                    expected_fk = sorted(row[2:] for row in contract.execute(f'PRAGMA foreign_key_list({name})'))
                    if actual_fk != expected_fk:
                        raise ValueError(f'Room foreign key contract mismatch: {name}')
                    for index in entity['indices']:
                        index_name = index['name']
                        if db.execute(f'PRAGMA index_info({index_name})').fetchall() != contract.execute(f'PRAGMA index_info({index_name})').fetchall():
                            raise ValueError(f'Room index contract mismatch: {index_name}')

        # Verify every text survives export exactly, and no category is empty.
        exported = {row[0]: row[1:] for row in db.execute('SELECT id,title,author,body FROM works')}
        for w in works:
            if exported[w['work_id']] != (w['title'], w['author'], '\n'.join(w['paragraphs'])):
                raise ValueError('Export changed a text')
        counts = db.execute('''SELECT c.kind,c.name,COUNT(wc.work_id) FROM categories c
            LEFT JOIN work_categories wc ON c.id=wc.category_id
            GROUP BY c.id ORDER BY c.kind,c.display_order''').fetchall()
        if any(count < 1 for _, _, count in counts):
            raise ValueError('An application category has no works')
        if not db.execute('''SELECT 1 FROM categories c JOIN work_categories wc ON c.id=wc.category_id
            JOIN works w ON w.id=wc.work_id WHERE c.kind='poet' AND c.name='张若虚'
            AND w.title LIKE '%春江花月夜%' LIMIT 1''').fetchone():
            raise ValueError('The author entry for 春江花月夜 is missing')
        for category_id, _, _, _ in category_rows:
            expected_ids = [row[0] for row in db.execute(
                'SELECT work_id FROM work_categories WHERE category_id=? ORDER BY display_order,work_id', (category_id,))]
            pages = []
            for offset in range(0, len(expected_ids), 20):
                pages.extend(row[0] for row in db.execute(
                    'SELECT w.id FROM work_categories wc JOIN works w ON w.id=wc.work_id '
                    'WHERE wc.category_id=? ORDER BY wc.display_order,w.id LIMIT 20 OFFSET ?', (category_id, offset)))
            if pages != expected_ids or len(pages) != len(set(pages)):
                raise ValueError('Category paging lost or repeated works')
        for kind in sorted({row[2] for row in category_rows}):
            join_table, foreign_key = ('game_questions', 'category_id') if kind == 'chain' else ('work_categories', 'category_id')
            query = (f'SELECT c.id FROM categories c JOIN {join_table} child '
                     f'ON c.id=child.{foreign_key} WHERE c.kind=? GROUP BY c.id ORDER BY c.display_order,c.id')
            expected = [row[0] for row in db.execute(query, (kind,))]
            actual = []
            for offset in range(0, len(expected), 20):
                lookahead = [row[0] for row in db.execute(query + ' LIMIT 21 OFFSET ?', (kind, offset))]
                if (len(lookahead) > 20) != (offset + 20 < len(expected)):
                    raise ValueError('Directory paging returned an invalid next-page flag')
                actual.extend(lookahead[:20])
            if actual != expected or len(actual) != len(set(actual)):
                raise ValueError('Directory paging lost or repeated categories')
        # Query shape used by the app must use the category-first index.
        plan = db.execute('EXPLAIN QUERY PLAN SELECT w.id,w.title FROM work_categories wc '
            'JOIN works w ON w.id=wc.work_id WHERE wc.category_id=? ORDER BY wc.display_order LIMIT 40', ('theme:0',)).fetchall()
        if not any('index_work_categories_category_id_display_order' in str(row) for row in plan):
            raise ValueError('Category paging query does not use its index')
        for term in ('静夜思', '春江花月夜'):
            if not db.execute('SELECT id FROM works WHERE title LIKE ?', (f'%{term}%',)).fetchall():
                raise ValueError(f'Chinese title search failed: {term}')
        if not db.execute('SELECT id FROM works WHERE body LIKE ?', ('%床前明月光%',)).fetchall():
            raise ValueError('Chinese body substring search failed')
        db.execute('VACUUM')
        db.close()
        # Install only a complete, checked database; never edit the old file in place.
        os.replace(temporary, output)
        manifest = {**metadata, 'size': output.stat().st_size,
                    'database_sha256': hashlib.sha256(output.read_bytes()).hexdigest()}
        output.with_suffix('.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        report = {**manifest, 'checks': ['integrity_check', 'foreign_keys', 'all_text_round_trip',
                   'category_coverage', 'poet_references', 'all_author_visibility', 'zhang_ruoxu_entry', 'reviewed_text_phrases',
                   'indexed_category_paging', 'all_category_pages', 'all_directory_pages', 'chinese_title_and_body_search'],
                  'categories': [{'kind': k, 'name': n, 'count': c} for k, n, c in counts],
                  'source_hashes': {k: hashlib.sha256(v).hexdigest() for k, v in raw.items()}}
        if room_checked:
            report['checks'].append('room_schema_contract')
        report['checks'].extend(['game_source_references', 'game_answer_uniqueness', 'game_category_coverage'])
        report['practice_questions'] = len(questions)
        report['practice_category_counts'] = game_counts
        report_path.parent.mkdir(parents=True, exist_ok=True)
        report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        (report_path.parent / 'authors.json').write_text(json.dumps({'scope': 'all_work_attributions',
            'author_entries': len(author_rows), 'authors': author_rows}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        (report_path.parent / 'practice.json').write_text(json.dumps({'status': 'derived_candidates_pending_review',
            'categories': game_counts, 'questions': questions}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        write_flying_assets(flying_index,flying_tracks,output.parent/'flying',report_path.parent/'flying-levels-report.json',fingerprint)
        print(compact({'works': len(works), 'categories': len(category_rows), 'bytes': manifest['size'], 'checks': report['checks']}))
    finally:
        db.close()
        if temporary.exists():
            temporary.unlink()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input-dir', type=Path, default=ROOT / 'data/source')
    parser.add_argument('--output', type=Path, default=ROOT / 'app/src/main/assets/content/poetry.db')
    parser.add_argument('--report', type=Path, default=ROOT / 'data/generated/content-report.json')
    args = parser.parse_args()
    build(args.input_dir, args.output, args.report)
