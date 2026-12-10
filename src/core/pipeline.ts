import type { Analyzer, FeatureKey, Features, Frame, Visualizer } from './types';

export type FeatureListener = (features: Readonly<Features>, frame: Frame) => void;

/**
 * Analyzer들을 의존 순서로 정렬해 실행하고, 결과를 Visualizer/리스너에 전달한다.
 * 오디오 입력과 무관하므로 테스트·오프라인 분석에서도 그대로 쓸 수 있다.
 */
export class Pipeline {
  private analyzers: Analyzer[] = [];
  private visualizers: Visualizer[] = [];
  private listeners = new Set<FeatureListener>();
  private latest: Features | null = null;

  addAnalyzer(analyzer: Analyzer): this {
    if (this.analyzers.some((a) => a.id === analyzer.id)) {
      throw new Error(`Analyzer '${analyzer.id}' is already registered`);
    }
    this.analyzers = sortByDependencies([...this.analyzers, analyzer]);
    return this;
  }

  addVisualizer(visualizer: Visualizer): this {
    this.visualizers.push(visualizer);
    return this;
  }

  onFeatures(listener: FeatureListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  process(frame: Frame): Features {
    const features: Features = {};
    for (const analyzer of this.analyzers) {
      if (!analyzer.requires.every((k) => features[k] !== undefined)) continue;
      const result = analyzer.analyze(frame, features);
      if (result !== undefined) (features as Record<string, unknown>)[analyzer.id] = result;
    }
    this.latest = features;
    for (const v of this.visualizers) v.push?.(features, frame);
    for (const l of this.listeners) l(features, frame);
    return features;
  }

  render(): void {
    for (const v of this.visualizers) v.render(this.latest);
  }

  reset(): void {
    this.latest = null;
    for (const a of this.analyzers) a.reset?.();
    for (const v of this.visualizers) v.reset?.();
  }

  get analyzerOrder(): FeatureKey[] {
    return this.analyzers.map((a) => a.id);
  }
}

function sortByDependencies(analyzers: Analyzer[]): Analyzer[] {
  const byId = new Map(analyzers.map((a) => [a.id, a]));
  const sorted: Analyzer[] = [];
  const state = new Map<FeatureKey, 'visiting' | 'done'>();

  const visit = (a: Analyzer) => {
    const s = state.get(a.id);
    if (s === 'done') return;
    if (s === 'visiting') throw new Error(`Circular analyzer dependency at '${a.id}'`);
    state.set(a.id, 'visiting');
    for (const dep of a.requires) {
      const d = byId.get(dep);
      if (d) visit(d); // 등록 안 된 의존성은 실행 시 skip 처리
    }
    state.set(a.id, 'done');
    sorted.push(a);
  };
  analyzers.forEach(visit);
  return sorted;
}
