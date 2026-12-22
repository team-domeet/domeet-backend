-- Keep the IDs already used by the signup screen and existing profiles.
INSERT INTO interests (id, name, display_order, is_active)
VALUES (30001, '맛집', 1, true),
       (30002, '카페', 2, true),
       (30003, '영화', 3, true),
       (30004, '여행', 4, true),
       (30005, '운동', 5, true),
       (30006, '게임', 6, true),
       (30007, '음악', 7, true),
       (30008, '술자리', 8, true),
       (30009, '전시', 9, true),
       (30010, '독서', 10, true),
       (30011, '캠핑', 11, true),
       (30012, '스포츠', 12, true),
       (30013, '요리', 13, true),
       (30014, '사진', 14, true),
       (30015, '반려동물', 15, true),
       (30016, '노래방', 16, true)
ON CONFLICT (id) DO NOTHING;
