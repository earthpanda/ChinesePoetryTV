"""Derive bounded practice candidates without editing the source texts."""
from collections import defaultdict
import hashlib
import json
import random
import re

ALIASES = str.maketrans({
    '風': '风', '雲': '云', '爲': '为', '後': '后', '衆': '众', '鷄': '鸡', '劒': '剑', '螘': '蚁', '歧': '岐',
    '蘭': '兰', '葉': '叶', '鳥': '鸟', '魚': '鱼', '橋': '桥', '樓': '楼', '關': '关', '鄉': '乡',
    '夢': '梦', '歸': '归', '別': '别', '劍': '剑', '煙': '烟', '書': '书', '燈': '灯',
})


def normalize(text):
    return text.translate(ALIASES)


def verse_material(works, curated):
    curated_ids = {w['work_id'] for p in curated for w in p['works']
                   if '古文' not in w['original_ref']['file']}
    clauses, pairs = {}, []
    for work in works:
        source_names = [r['file'] for r in work['source_records']]
        eligible = (work['work_id'] in curated_ids or any('诗词' in s or '学段精选_原文' in s for s in source_names))
        if not eligible or any('古文' in s for s in source_names) or '存目' in work['title']:
            continue
        chunks = re.split(r'[，。！？；：、,;!?\n]+', '\n'.join(work['paragraphs']))
        parsed = []
        for chunk in chunks:
            text = chunk.strip().strip('“”‘’「」『』')
            if re.match(r'^[一二三四五六七八九〇零十]{4}年', text):
                text = ''
            # Invalid segments remain barriers; never join across a preface/note.
            text = text if re.fullmatch(r'[\u3400-\u9fff]{3,12}', text) else None
            parsed.append(text)
            if text:
                clauses.setdefault(normalize(text), (text, work))
        for first, second in zip(parsed, parsed[1:]):
            if first and second and normalize(first) != normalize(second):
                pairs.append((first, second, work))
    return clauses, pairs


def couplet_material(works,curated):
    _,adjacent=verse_material(works,curated)
    result=[];seen=set()
    for first,second,work in adjacent:
        if len(first)!=len(second) or len(first) not in (5,7):
            continue
        pattern=(r'(?:^|[。！？；.!?;\n])\s*[“「『]?'+re.escape(first)+r'[，,]\s*'+
                 re.escape(second)+r'(?=\s*[”」』]?(?:[。！？；.!?;\n]|$))')
        if not re.search(pattern,'\n'.join(work['paragraphs'])):
            continue
        signature=(normalize(first),normalize(second))
        if signature in seen:
            continue
        seen.add(signature);result.append((first,second,work))
    return result


def generate(works, curated, rules):
    clauses, pairs = verse_material(works, curated)
    pool = sorted(clauses)
    if len(pool) < 4:
        raise ValueError('Not enough complete verse clauses')
    categories, questions, links = [], [], set()

    def add(category, prompt, answer, work, forbidden, candidate_pool=None):
        ident = hashlib.sha256((category + '\n' + normalize(prompt) + '\n' + normalize(answer)).encode()).hexdigest()[:20]
        rng = random.Random(ident)
        candidates = (pool if candidate_pool is None else candidate_pool).copy()
        rng.shuffle(candidates)
        wrong = [clauses[s][0] for s in candidates if not forbidden(s)][:3]
        if len(wrong) != 3:
            return
        choices = wrong + [answer]
        rng.shuffle(choices)
        questions.append({'id': ident, 'category_id': category, 'work_id': work['work_id'],
            'prompt': prompt, 'answer': answer, 'choices': choices,
            'explanation': f"《{work['title']}》 · {work['author'] or '作者待核'}\n{answer}",
            'review_status': 'derived_candidate_pending_review'})
        links.add((work['work_id'], category))

    for order, char in enumerate(rules['flying_characters']):
        category = 'flying:' + char
        categories.append((category, char, 'flying', order))
        eligible = [(key, line, work) for key, (line, work) in clauses.items() if char in key]
        eligible.sort(key=lambda row: (len(row[1]), row[0]))
        for _, line, work in eligible[:rules['max_flying_questions_per_character']]:
            add(category, f'请选择含「{char}」的诗句', line, work, lambda candidate: char in candidate)

    pairs=couplet_material(works,curated)
    chain_pool=sorted({normalize(line) for first,second,_ in pairs for line in (first,second)})
    modes = {'next': ('接下一句', '下'), 'previous': ('接上一句', '上')}
    valid_by_mode={}
    for order, mode in enumerate(rules['chain_modes']):
        title, direction = modes[mode]
        category = 'chain:' + mode
        categories.append((category, title, 'chain', order))
        valid_answers = defaultdict(set)
        candidates = []
        for first, second, work in pairs:
            cue, answer = (first, second) if mode == 'next' else (second, first)
            valid_answers[normalize(cue)].add(normalize(answer))
            candidates.append((cue, answer, work))
        valid_by_mode[mode]=valid_answers
        seen = set()
        for cue, answer, work in candidates:
            signature = (normalize(cue), normalize(answer))
            if signature in seen:
                continue
            seen.add(signature)
            add(category, f'接{direction}一句：\n{cue}', answer, work,
                lambda candidate, cue=cue: candidate in valid_answers[normalize(cue)] or candidate == normalize(cue),
                [line for line in chain_pool if len(line)==len(normalize(answer))])
            if sum(q['category_id'] == category for q in questions) >= rules['max_chain_questions_per_mode']:
                break
    mixed='chain:mixed'
    categories.append((mixed,'诗词接龙','chain',len(modes)))
    for first,second,work in pairs[:rules['max_chain_questions_per_mode']]:
        mode=random.Random(normalize(first)+'\n'+normalize(second)).choice(('next','previous'))
        cue,answer=(first,second) if mode=='next' else (second,first)
        direction='下' if mode=='next' else '上'
        valid=valid_by_mode[mode]
        add(mixed,f'接{direction}一句：\n{cue}',answer,work,
            lambda candidate,cue=cue,valid=valid: candidate in valid[normalize(cue)] or candidate==normalize(cue),
            [line for line in chain_pool if len(line)==len(normalize(answer))])
    if len({q['id'] for q in questions}) != len(questions):
        raise ValueError('Duplicate practice questions')
    for q in questions:
        source = next(w for w in works if w['work_id'] == q['work_id'])
        if q['answer'] not in ''.join(source['paragraphs']):
            raise ValueError('Practice answer is absent from its original text')
        choices = q['choices']
        if len({normalize(c) for c in choices}) != 4 or choices.count(q['answer']) != 1:
            raise ValueError('Ambiguous practice answer')
        if q['category_id'].startswith('flying:'):
            char = q['category_id'].split(':')[1]
            if sum(char in normalize(c) for c in choices) != 1:
                raise ValueError('Flying-character distractor contains the target')
        if q['category_id'].startswith('chain:'):
            cue=q['prompt'].split('\n',1)[1]
            if len(cue)!=len(q['answer']) or len(cue) not in (5,7) or any(len(c)!=len(cue) for c in choices):
                raise ValueError('Chain options must be complete matching-length verses')
            previous=q['prompt'].startswith('接上一句')
            first,second=(q['answer'],cue) if previous else (cue,q['answer'])
            pattern=(r'(?:^|[。！？；.!?;\n])\s*[“「『]?'+re.escape(first)+r'[，,]\s*'+
                     re.escape(second)+r'(?=\s*[”」』]?(?:[。！？；.!?;\n]|$))')
            if not re.search(pattern,'\n'.join(source['paragraphs'])):
                raise ValueError('Chain question crosses a couplet boundary')
            if cue=='春风吹又生' and (not previous or q['answer']!='野火烧不尽'):
                raise ValueError('Spring-breeze couplet direction regression')
            if cue=='野火烧不尽' and (previous or q['answer']!='春风吹又生'):
                raise ValueError('Wildfire couplet direction regression')
    counts = {cat[0]: sum(q['category_id'] == cat[0] for q in questions) for cat in categories}
    if any(n < 4 for n in counts.values()):
        raise ValueError('A practice category has insufficient material')
    return categories, questions, links, counts
