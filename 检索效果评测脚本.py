# -*- coding: utf-8 -*-
"""
AgriNav 知识库检索效果评测
在数据层复现三种检索方式，用同一套标注题对比：
  1) BM25        ：单路关键词（优化前基线）
  2) Hybrid      ：BM25 + 向量 kNN，RRF 融合
  3) Hybrid+Rerank：在 Hybrid 基础上用 qwen3-rerank 精排
指标：Recall@1 / Recall@4 / MRR / nDCG@4
配置：DASHSCOPE_API_KEY、DASHSCOPE_HOST 必填，ES_URL、KNOWLEDGE_INDEX 可选
"""
import json
import math
import os
import sys
import urllib.request

# 接入参数一律从环境变量读取，禁止把密钥写进脚本（历史版本曾硬编码，已作废）。
# 运行前先导出：
#   DASHSCOPE_API_KEY  阿里云百炼 API Key（必填）
#   DASHSCOPE_HOST     百炼业务空间地址（必填，形如 https://<业务空间>.maas.aliyuncs.com）
#   ES_URL             Elasticsearch 地址，默认 http://localhost:9200
#   KNOWLEDGE_INDEX    被测索引名，默认 agri_knowledge
ES = os.getenv("ES_URL", "http://localhost:9200")
HOST = os.getenv("DASHSCOPE_HOST", "").rstrip("/")
KEY = os.getenv("DASHSCOPE_API_KEY", "")
INDEX = os.getenv("KNOWLEDGE_INDEX", "agri_knowledge")

RRF_K = 60
PER_SIZE = 10
CANDIDATES = 10
TOP_K = 4

# 24 题：机手口语化提问 + 人工标注的正确 docId
CASES = [
    ("下地干活和收工的时候要走什么流程？", "KB-001"),
    ("我开着机器不小心开出地块范围了咋办？", "KB-002"),
    ("平台上的活儿我怎么才能抢到自己名下？", "KB-003"),
    ("这一块地到底多少亩是怎么算出来的？", "KB-004"),
    ("在田里干活有啥要注意的安全规矩不？", "KB-005"),
    ("机器陷进泥里出不来了该找谁帮忙？", "KB-006"),
    ("连着干太久太累了能不能歇，一天能干几个小时？", "KB-007"),
    ("地里有电线杆或者大坑我该怎么处理？", "KB-008"),
    ("打一亩地到底给多少钱，谁定的？", "KB-009"),
    ("我干完活多久能拿到钱，怎么结账？", "KB-010"),
    ("我觉得给我算的亩数不对怎么申诉？", "KB-011"),
    ("什么情况下会从我工钱里扣钱？", "KB-012"),
    ("出了哪些事我必须上报给平台？", "KB-013"),
    ("我报的工单多久有人处理，超时谁负责？", "KB-014"),
    ("我跟农户闹僵了平台怎么调解？", "KB-015"),
    ("机器坏了我要停工的话怎么报备？", "KB-016"),
    ("我登不进去账号了怎么弄？", "KB-017"),
    ("这个手机软件上的按钮都是干啥的？", "KB-018"),
    ("地图上我的位置一直不动怎么回事？", "KB-019"),
    ("这个智能助手啥能问啥不能问？", "KB-020"),
    ("大夏天顶着太阳干活有没有额外的补贴？", "KB-AL-001"),
    ("无人机洒一亩地大概要飞多久？", "KB-AL-002"),
    ("飞机洒药一亩地多少钱？", "KB-009"),
    ("作业越界了会有什么后果？", "KB-002"),
]


def http_json(url, payload=None, headers=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(url, data=data, headers=headers or {})
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.loads(resp.read().decode("utf-8"))


AUTH = {"Authorization": "Bearer " + KEY, "Content-Type": "application/json"}


def embed(text):
    d = http_json(HOST + "/compatible-mode/v1/embeddings", {
        "model": "text-embedding-v3",
        "input": text,
        "dimensions": 1024,
        "encoding_format": "float",
    }, AUTH)
    return d["data"][0]["embedding"]


def _docids(hits):
    return [h["_source"]["docId"] for h in hits]


def bm25(query, size=PER_SIZE):
    body = {
        "size": size,
        "query": {"multi_match": {"query": query, "fields": ["title^2", "content"]}},
    }
    d = http_json(ES + "/" + INDEX + "/_search", body, {"Content-Type": "application/json"})
    return _docids(d["hits"]["hits"])


def knn(query, size=PER_SIZE):
    vector = embed(query)
    body = {
        "size": size,
        "knn": {
            "field": "embedding",
            "query_vector": vector,
            "num_candidates": size * 2,
            "k": size,
        },
    }
    d = http_json(ES + "/" + INDEX + "/_search", body, {"Content-Type": "application/json"})
    return _docids(d["hits"]["hits"])


def rrf(ranked_lists, top):
    scores = {}
    for ranked in ranked_lists:
        for rank, doc in enumerate(ranked):
            scores[doc] = scores.get(doc, 0.0) + 1.0 / (RRF_K + rank + 1)
    return sorted(scores, key=lambda x: scores[x], reverse=True)[:top]


def fetch_docs(docids):
    body = {"size": len(docids), "query": {"terms": {"docId": docids}}}
    d = http_json(ES + "/" + INDEX + "/_search", body, {"Content-Type": "application/json"})
    src = {h["_source"]["docId"]: h["_source"] for h in d["hits"]["hits"]}
    return [src[x] for x in docids]


def rerank(question, candidate_docids, top):
    docs = fetch_docs(candidate_docids)
    documents = []
    for d in docs:
        t = d.get("title") or ""
        documents.append((t + "。" + d["content"]) if t else d["content"])
    d = http_json(HOST + "/compatible-api/v1/reranks", {
        "model": "qwen3-rerank",
        "query": question,
        "documents": documents,
        "top_n": top,
    }, AUTH)
    return [candidate_docids[r["index"]] for r in d["results"]]


def search_bm25(q):
    return bm25(q, PER_SIZE)[:TOP_K]


def search_hybrid(q):
    return rrf([bm25(q), knn(q)], CANDIDATES)[:TOP_K]


def search_hybrid_rerank(q):
    candidates = rrf([bm25(q), knn(q)], CANDIDATES)
    return rerank(q, candidates, TOP_K)


def metrics(ranked, gold):
    r1 = 1.0 if gold in ranked[:1] else 0.0
    r4 = 1.0 if gold in ranked[:TOP_K] else 0.0
    rr = 1.0 / (ranked.index(gold) + 1) if gold in ranked else 0.0
    if gold in ranked[:TOP_K]:
        pos = ranked.index(gold) + 1
        ndcg = 1.0 / math.log2(pos + 1)  # 单相关文档，IDCG@4 = 1
    else:
        ndcg = 0.0
    return r1, r4, rr, ndcg


MODES = [
    ("BM25", search_bm25),
    ("Hybrid", search_hybrid),
    ("Hybrid+Rerank", search_hybrid_rerank),
]


def main():
    if not KEY or not HOST:
        sys.exit("缺少环境变量：请先导出 DASHSCOPE_API_KEY 与 DASHSCOPE_HOST 再运行评测")
    agg = {name: [0.0, 0.0, 0.0, 0.0] for name, _ in MODES}
    n = len(CASES)
    detail = []
    for question, gold in CASES:
        row = {"q": question, "gold": gold}
        for name, fn in MODES:
            ranked = fn(question)
            row[name] = ranked
            m = metrics(ranked, gold)
            for i in range(4):
                agg[name][i] += m[i]
        detail.append(row)

    print("=" * 78)
    print("逐题结果（√=top1命中，○=top4命中但非第一，×=top4未命中）")
    print("=" * 78)
    for row in detail:
        print("Q: %s" % row["q"])
        print("  正确: %s" % row["gold"])
        for name, _ in MODES:
            ranked = row[name]
            mark = "√" if ranked and ranked[0] == row["gold"] else (
                "○" if row["gold"] in ranked[:TOP_K] else "×")
            print("  [%s] %-14s %s" % (mark, name, ranked))
        print("-" * 78)

    print("=" * 78)
    print("整体指标（%d 题，平均值）" % n)
    print("=" * 78)
    print("%-16s %-10s %-10s %-10s %-10s" %
          ("检索方式", "Recall@1", "Recall@4", "MRR", "nDCG@4"))
    base = None
    for name, _ in MODES:
        a = agg[name]
        vals = [a[0] / n, a[1] / n, a[2] / n, a[3] / n]
        if base is None:
            base = vals
        print("%-16s %-10.4f %-10.4f %-10.4f %-10.4f" % (name, *vals))

    print("-" * 78)
    print("相对 BM25 基线的绝对提升（百分点）")
    for name, _ in MODES[1:]:
        a = [x / n for x in agg[name]]
        deltas = [(a[i] - base[i]) * 100 for i in range(4)]
        print("%-16s Recall@1 +%.1f | Recall@4 +%.1f | MRR +%.1f | nDCG@4 +%.1f"
              % (name, deltas[0], deltas[1], deltas[2], deltas[3]))


if __name__ == "__main__":
    main()
