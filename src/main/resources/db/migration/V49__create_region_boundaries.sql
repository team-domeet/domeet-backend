CREATE TABLE region_boundaries (
    code VARCHAR(20) PRIMARY KEY REFERENCES regions(code),
    version DATE NOT NULL,
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    bounds BOX NOT NULL,
    geometry JSON NOT NULL,
    CHECK (bounds @> point(longitude, latitude)),
    CHECK (geometry->>'type' IN ('Polygon', 'MultiPolygon'))
);

CREATE INDEX idx_region_bounds ON region_boundaries USING gist (bounds);
CREATE INDEX idx_regions_active_children ON regions (parent_code, code) WHERE is_active;
