import type { Meeting } from "./types";
import { normalizeHandoff } from "./handoff";
import type {
  Book,
  Extension,
  Nearby,
  Place,
  Transaction,
  UserBook,
} from "./types";

export const demoBooks: Book[] = [
  {
    isbn13: "9788936434267",
    title: "채식주의자",
    author: "한강",
    publisher: "창비",
  },
  {
    isbn13: "9788936434595",
    title: "작별하지 않는다",
    author: "한강",
    publisher: "문학동네",
  },
  {
    isbn13: "9788936434120",
    title: "소년이 온다",
    author: "한강",
    publisher: "창비",
  },
  {
    isbn13: "9788954651134",
    title: "아몬드",
    author: "손원평",
    publisher: "창비",
  },
  {
    isbn13: "9788932917245",
    title: "데미안",
    author: "헤르만 헤세",
    publisher: "열린책들",
  },
  {
    isbn13: "9788937461033",
    title: "노르웨이의 숲",
    author: "무라카미 하루키",
    publisher: "민음사",
  },
];
export function demoState() {
  const later = (days: number) =>
    new Date(Date.now() + days * 86400000).toISOString();
  const inventory: UserBook[] = demoBooks.slice(0, 3).map((b, i) => ({
    ...b,
    id: i + 101,
    locationId: 1,
    status: "AVAILABLE",
    shareType: i === 1 ? "GIVEAWAY" : "RENT",
    loanPeriodDays: i === 1 ? null : 14,
    comment: "깨끗하게 읽은 책이에요. 함께 읽어요.",
    handoffSourcePlaceId: 2,
    handoffSourcePlace: {
      visibility: "PUBLIC",
      label: "서울역 만남 장소",
      address: "서울특별시 청파로 378",
      lat: 37.553887,
      lon: 126.969881,
    },
    handoffPlace: normalizeHandoff({
      visibility: i === 1 ? "AREA" : "PUBLIC",
      label: i === 1 ? "중구 일대" : "서울역 만남 장소 (예시)",
      address: "서울특별시 청파로 378",
      lat: 37.553887,
      lon: 126.969881,
      availability: "평일 19~21시",
    }),
  }));
  const places: Place[] = [
    {
      id: 1,
      label: "우리 동네",
      address: "서울특별시 마포구",
      lat: 37.5665,
      lon: 126.978,
      is_active: true,
    },
  ];
  const applications: Transaction[] = [
    {
      id: 201,
      userBookId: 101,
      ownerId: 1,
      applicantId: 2,
      status: "REQUESTED",
      expiresAt: later(3),
    },
  ];
  const loans: Transaction[] = [
    {
      id: 301,
      userBookId: 104,
      ownerId: 2,
      borrowerId: 1,
      status: "APPROVED",
      pickupExpiresAt: later(3),
    },
  ];
  const giveaways: Transaction[] = [
    {
      id: 401,
      userBookId: 102,
      giverId: 1,
      receiverId: 2,
      status: "REQUESTED",
    },
  ];
  return {
    savedPlaces: [
      {
        id: 1,
        place: {
          visibility: "PUBLIC",
          label: places[0].label,
          address: places[0].address,
          lat: places[0].lat,
          lon: places[0].lon,
        },
        storageLocationId: 1,
        active: true,
        storedBookCount: 3,
        referenced: true,
        locked: false,
      },
      {
        id: 2,
        place: {
          visibility: "PUBLIC",
          label: "서울역 만남 장소",
          address: "서울특별시 청파로 378",
          lat: 37.553887,
          lon: 126.969881,
        },
        active: true,
        storedBookCount: 0,
        referenced: true,
        locked: false,
      },
    ] as import("./types").SavedPlace[],
    inventory,
    places,
    applications,
    loans,
    giveaways,
    extensions: [] as Extension[],
    meetings: {
      "loan:301": {
        userBookId: 104,
        ownerId: 2,
        revision: 1,
        confirmed: false,
        label: "서울역 만남 장소 (예시)",
        address: "서울특별시 청파로 378",
        lat: 37.553887,
        lon: 126.969881,
      },
    } as Record<string, Meeting>,
  };
}
export function demoNearby(isbn: string): Nearby[] {
  const base =
    110 +
    Math.max(
      0,
      demoBooks.findIndex((b) => b.isbn13 === isbn),
    ) *
      2;
  return [
    {
      type: "PRIVATE",
      userBookId: base,
      owner: "책 읽는 이웃",
      handoffPlace: {
        visibility: "PUBLIC",
        label: "서울역 만남 장소 (예시)",
        address: "서울특별시 청파로 378",
        lat: 37.553887,
        lon: 126.969881,
        availability: "평일 19~21시",
      },
      shareType: "RENT",
      loanPeriodDays: 14,
      distanceMinKm: 0,
      distanceMaxKm: 1,
    },
    {
      type: "PRIVATE",
      userBookId: base + 1,
      owner: "초록 책장",
      handoffPlace: normalizeHandoff({
        visibility: "AREA",
        label: "중구 일대",
        lat: 37.56,
        lon: 126.98,
        availability: "주말 오후",
      }),
      shareType: "GIVEAWAY",
      distanceMinKm: 1,
      distanceMaxKm: 2,
    },
    {
      type: "LIBRARY",
      label: "서울도서관 (데모)",
      address: "서울특별시 중구 세종대로 110",
      lat: 37.5663,
      lon: 126.9779,
      homepage: "https://lib.seoul.go.kr/",
      distanceMinKm: 1,
      distanceMaxKm: 2,
    },
  ];
}
