export type ShareType = "RENT" | "GIVEAWAY";
export interface AreaBounds {
  south: number;
  north: number;
  west: number;
  east: number;
}
export interface HandoffPlace {
  visibility: "PUBLIC" | "AREA";
  label: string;
  address?: string | null;
  lat: number;
  lon: number;
  availability?: string;
  area?: AreaBounds | null;
}
export interface SavedPlace {
  id: number;
  place: HandoffPlace;
  storageLocationId?: number | null;
  active?: boolean;
  storedBookCount?: number;
  locked?: boolean;
  referenced?: boolean;
  requiresExactLocation?: boolean;
}
export interface Book {
  isbn13: string;
  title: string;
  author: string;
  publisher: string;
  image?: string;
  imageURL?: string;
  class_nm?: string;
}
export interface UserBook extends Book {
  updated_at?: string;
  locationId?: number;
  handoffPlace?: HandoffPlace | null;
  handoffSourcePlace?: HandoffPlace | null;
  handoffSourcePlaceId?: number | null;
  id: number;
  status: string;
  shareType: ShareType;
  loanPeriodDays: number | null;
  comment?: string;
  lat?: number;
  lon?: number;
}
export interface Place {
  id: number;
  label: string;
  address: string;
  lat: number;
  lon: number;
  is_active: boolean;
}
export interface Nearby {
  handoffPlace?: HandoffPlace;
  libraryCode?: string;
  address?: string;
  lat?: number;
  lon?: number;
  homepage?: string;
  phone?: string;
  type: string;
  userBookId?: number;
  owner?: string;
  label?: string;
  shareType?: ShareType;
  loanPeriodDays?: number;
  distanceMinKm: number;
  distanceMaxKm: number;
}
export interface Page<T> {
  items: T[];
  page: number;
  totalPages: number;
  totalElements: number;
}
export type TransactionKind = "application" | "loan" | "giveaway";
export interface Transaction {
  title?: string;
  bookStatus?: string;
  meetingConfirmed?: boolean;
  meetingRevision?: number;
  id: number;
  userBookId: number;
  ownerId?: number;
  applicantId?: number;
  borrowerId?: number;
  giverId?: number;
  receiverId?: number;
  status: string;
  requestedAt?: string;
  expiresAt?: string;
  pickupExpiresAt?: string;
  dueDate?: string;
  extensionCount?: number;
  overdue?: boolean;
}
export interface Extension {
  id: number;
  loanHistoryId: number;
  requestedDays: number;
  status: string;
  comment?: string;
}
export interface ExactLocation {
  label: string;
  address: string;
  lat: number;
  lon: number;
}
export interface Meeting {
  userBookId: number;
  ownerId: number;
  label: string | null;
  address: string | null;
  lat: number | null;
  lon: number | null;
  revision: number;
  confirmed: boolean;
  proposedAt?: string;
  confirmedAt?: string;
}
export interface Tokens {
  accessToken?: string;
  preAuthToken?: string;
  requiresTwoFactor: boolean;
}
export interface Notice {
  eventId?: string;
  type: string;
  message?: string;
  content?: Record<string, string>;
  timestamp?: string;
}
export interface Action {
  key: string;
  label: string;
  danger?: boolean;
}
