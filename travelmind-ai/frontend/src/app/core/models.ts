export type CostSource = 'FREE' | 'LISTED' | 'ESTIMATE' | 'USER';

export interface ProfileStats {
  trips: number;
  upcomingTrips: number;
  savedPlaces: number;
  countriesOrCities: number;
}

export interface User {
  id: number;
  name: string;
  email: string;
  role: 'USER' | 'ADMIN';
  preferredCurrency: string;
  bio: string | null;
  homeCity: string | null;
  travelStyle: string | null;
  favouriteInterests: string[];
  avatarUrl: string | null;
  createdAt: string;
  stats: ProfileStats | null;
}

export interface AuthResponse {
  token: string;
  user: User;
}

export interface CostEstimate {
  amount: number;
  currency: string;
  source: CostSource;
  label: string;
}

export interface Place {
  id: number;
  name: string;
  category: string;
  lat: number;
  lon: number;
  address: string | null;
  website: string | null;
  phone: string | null;
  openingHours: string | null;
  cuisine: string | null;
  imageUrl: string | null;
  description: string | null;
  indoor: boolean;
  osmUrl: string | null;
  directionsUrl: string;
  estimatedCost: CostEstimate | null;
  distanceKm: number | null;
}

export interface Cost {
  amountPerPerson: number | null;
  amountTotal: number | null;
  currency: string;
  source: CostSource;
  label: string;
}

export interface Leg {
  distanceKm: number;
  durationMinutes: number;
}

export interface Stop {
  id: number;
  position: number;
  place: Place;
  cost: Cost;
  visitMinutes: number;
  reason: string | null;
  notes: string | null;
  travelFromPrevious: Leg | null;
  arrival: string;
  departure: string;
}

export interface Route {
  distanceKm: number;
  durationMinutes: number;
  geometry: [number, number][];
  source: 'osrm' | 'estimate' | string;
}

export interface Day {
  id: number;
  dayNumber: number;
  date: string | null;
  theme: string | null;
  notes: string | null;
  route: Route | null;
  stops: Stop[];
}

export interface Budget {
  currency: string;
  totalBudget: number;
  accommodation: number;
  food: number;
  activities: number;
  transport: number;
  planned: number;
  remaining: number;
  overBudget: boolean;
  estimatedItems: number;
  warnings: string[];
}

export interface Trip {
  id: number | null;
  title: string;
  destination: string;
  center: [number, number] | null;
  startDate: string | null;
  endDate: string | null;
  durationDays: number;
  totalBudget: number;
  currency: string;
  status: 'DRAFT' | 'PLANNED';
  interests: string[];
  travelStyle: 'BUDGET' | 'MODERATE' | 'LUXURY';
  transport: 'DRIVING' | 'WALKING' | 'PUBLIC';
  pace: 'RELAXED' | 'BALANCED' | 'PACKED';
  groupSize: number;
  includeAccommodation: boolean;
  accommodation: Place | null;
  aiSummary: string | null;
  generatedBy: string | null;
  days: Day[];
  budget: Budget;
  ownerName: string | null;
  updatedAt: string;
}

export interface TripSummary {
  id: number;
  title: string;
  destination: string;
  startDate: string | null;
  endDate: string | null;
  durationDays: number;
  totalBudget: number;
  currency: string;
  status: string;
  stopCount: number;
  coverImage: string | null;
  createdAt: string;
  upcoming: boolean;
}

export interface ActionResult {
  trip: Trip;
  message: string;
}

export interface GeocodeResult {
  name: string;
  displayName: string;
  lat: number;
  lon: number;
  country: string | null;
}

export interface DayWeather {
  dayNumber: number;
  date: string;
  summary: string;
  tempMaxC: number | null;
  tempMinC: number | null;
  precipitationProbability: number | null;
  wet: boolean;
  advice: string[];
}

export interface Weather {
  available: boolean;
  coverage: string;
  days: DayWeather[];
}

export interface SuggestedAction {
  type: 'OPTIMISE' | 'CHEAPEN' | 'FIT_BUDGET' | 'SET_BUDGET' | 'RAIN_PLAN' | 'REGENERATE_DAY';
  label: string;
  amount: number | null;
  dayNumber: number | null;
}

export interface ChatResponse {
  reply: string;
  actions: SuggestedAction[];
  answeredBy: string;
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
  actions?: SuggestedAction[];
}

export interface Meta {
  currencies: string[];
  interests: string[];
  categories: string[];
  aiProvider: string;
  aiAvailable: boolean;
}

export interface ShareLink {
  token: string;
  url: string;
  expiresAt: string | null;
}

export interface AdminStats {
  users: number;
  admins: number;
  trips: number;
  tripsLast7Days: number;
  aiProvider: string;
  usageLast24h: { kind: string; provider: string; success: boolean; total: number }[];
  recentErrors: { at: string; kind: string; provider: string; detail: string }[];
  popularDestinations: { destination: string; trips: number }[];
  openReports: number;
}

export interface AdminUser {
  id: number;
  name: string;
  email: string;
  role: 'USER' | 'ADMIN';
  enabled: boolean;
  createdAt: string;
  trips: number;
}

export interface Report {
  id: number;
  shareToken: string;
  reason: string;
  status: 'OPEN' | 'RESOLVED' | 'DISMISSED';
  createdAt: string;
}

export interface CreateTripRequest {
  title?: string;
  destination: string;
  lat?: number;
  lon?: number;
  startDate?: string | null;
  durationDays: number;
  totalBudget: number;
  currency: string;
  interests: string[];
  travelStyle: string;
  transport: string;
  pace: string;
  groupSize: number;
  includeAccommodation: boolean;
}

export type UpdatePreferences = Partial<Omit<CreateTripRequest, 'destination' | 'lat' | 'lon'>>;

/** Turn-by-turn directions for one leg. source is "estimate" when only a straight line is known. */
export interface DirectionStep {
  instruction: string;
  type: string;
  modifier: string;
  road: string;
  distanceMeters: number;
  durationSeconds: number;
  location: [number, number];
}
export interface Directions {
  distanceMeters: number;
  durationSeconds: number;
  geometry: [number, number][];
  steps: DirectionStep[];
  source: 'osrm' | 'estimate';
}
