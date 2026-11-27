export type BoundaryViolation = {
  fileName: string;
  line: number;
  construct: string;
};

export function findManualApiDecoders(sourceText: string, fileName: string): BoundaryViolation[];
