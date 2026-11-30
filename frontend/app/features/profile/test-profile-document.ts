import type { ProfileDocumentResponse } from "../../api/generated/types.gen";

export const emptyProfileDocument = {
  standard: {
    preferredName: null,
    pronouns: null,
    location: null,
    timeZone: null,
    phone: null,
    workingPattern: null,
    responsibilities: null,
    skills: [],
    expertise: [],
    links: [],
  },
  customValues: [],
  definitions: [],
  hiddenDefinitionIds: [],
  version: 0,
  userVersion: 0,
  positionVersion: null,
  photoUrl: null,
} satisfies ProfileDocumentResponse;
