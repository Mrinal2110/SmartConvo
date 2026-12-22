import sys, numpy as np
path, out, recall = sys.argv[1], sys.argv[2], float(sys.argv[3]) if len(sys.argv) > 3 else 0.97
rows = [l.rstrip('\n').split('\t') for l in open(path)][1:]
y = np.array([int(r[1]) for r in rows], float); X = np.array([[float(v) for v in r[2:]] for r in rows])
qid = [r[0] for r in rows]
w = np.zeros(X.shape[1]); pos = y.mean(); sw = np.where(y == 1, 0.5 / pos, 0.5 / (1 - pos))
for it in range(6000):
    p = 1 / (1 + np.exp(-X @ w)); g = X.T @ ((p - y) * sw) / len(y) + 0.01 * np.r_[0, w[1:]]
    w -= 0.5 * g
p = 1 / (1 + np.exp(-X @ w))
# threshold: keep `recall` of the true answer units
t = np.quantile(p[y == 1], 1 - recall)
# per question: is the best-scoring unit a true one?
best = {}
for q, s, l in zip(qid, p, y):
    if q not in best or s > best[q][0]: best[q] = (s, l)
top1 = np.mean([l for s, l in best.values() if any(y[i] == 1 for i, qq in enumerate(qid) if qq == q)]) if False else None
print('weights', ' '.join('%.3f' % v for v in w)); print('threshold %.3f' % t)
print('pairs: pos kept %.2f, neg rejected %.2f' % ((p[y == 1] >= t).mean(), (p[y == 0] < t).mean()))
open(out, 'w').write(' '.join('%.6f' % v for v in w) + ' %.6f\n' % t)
