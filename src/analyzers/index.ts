import { Pipeline } from '../core/pipeline';
import { FormantAnalyzer, type FormantOptions } from './formants';
import { LevelAnalyzer } from './level';
import { PitchAnalyzer, type PitchOptions } from './pitch';
import { SpectrumAnalyzer } from './spectrum';
import { VocalTractAnalyzer, type VocalTractOptions } from './vocal-tract';

export { FormantAnalyzer, LevelAnalyzer, PitchAnalyzer, SpectrumAnalyzer, VocalTractAnalyzer };

export interface DefaultPipelineOptions {
  pitch?: Partial<PitchOptions>;
  formants?: Partial<FormantOptions>;
  vocalTract?: Partial<VocalTractOptions>;
}

/** 1단계(MVP) 분석기 묶음: 레벨, 스펙트럼, 음정, 포먼트, 성도 단면적 */
export function createDefaultPipeline(opts: DefaultPipelineOptions = {}): Pipeline {
  const formants = new FormantAnalyzer(opts.formants);
  return new Pipeline()
    .addAnalyzer(new LevelAnalyzer())
    .addAnalyzer(new SpectrumAnalyzer())
    .addAnalyzer(new PitchAnalyzer(opts.pitch))
    .addAnalyzer(formants)
    .addAnalyzer(new VocalTractAnalyzer(formants, opts.vocalTract));
}
