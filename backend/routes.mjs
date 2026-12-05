const sites = [
  [4.0245, 9.7061], [4.0515, 9.6971], [4.0656, 9.7103],
  [4.0924, 9.7395], [4.0488, 9.7510], [4.0740, 9.6724],
];

// Same scatter as DoualaSeed.position so routes end at the seeded pins.
const jobOffsets = [[0, 0], [0.0031, -0.0024], [-0.0027, -0.0035], [0.0018, 0.0041]];
const crewSites = [
  [4.0712, 9.7431], [4.1023, 9.7591], [4.0627, 9.7228],
  [4.0461, 9.7365], [4.0786, 9.7682], [4.0395, 9.6905],
];

export function seededDestination(index) {
  if (index >= 24) {
    const crew = index - 24;
    const [lat, lon] = crewSites[Math.floor(crew / 2)];
    const [dLat, dLon] = jobOffsets[1 + crew % 2];
    return { latitude: lat + dLat, longitude: lon + dLon };
  }
  const siteIndex = Math.floor(index / 4);
  const [lat, lon] = sites[siteIndex];
  const [dLat, dLon] = jobOffsets[(index % 4 + siteIndex) % 4];
  return { latitude: lat + dLat, longitude: lon + dLon };
}

export function validRouteRequest(request) {
  return request && /^job-([1-9]|[12][0-9]|3[0-6])$/.test(request.interventionId) &&
    Number.isFinite(request.latitude) && Math.abs(request.latitude) <= 90 &&
    Number.isFinite(request.longitude) && Math.abs(request.longitude) <= 180;
}

export function googleRoutes(apiKey) {
  if (!apiKey) return undefined;
  let windowStarted = 0;
  let requests = 0;
  return async ({ interventionId, latitude, longitude }) => {
    const now = Date.now();
    if (now - windowStarted >= 60_000) {
      requests = 0;
      windowStarted = now;
    }
    if (++requests > 15) return null;
    const index = Number(interventionId.slice(4)) - 1;
    const destination = seededDestination(index);
    const response = await fetch('https://routes.googleapis.com/directions/v2:computeRoutes', {
      method: 'POST',
      signal: AbortSignal.timeout(4500),
      headers: {
        'Content-Type': 'application/json',
        'X-Goog-Api-Key': apiKey,
        'X-Goog-FieldMask': 'routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline',
      },
      body: JSON.stringify({
        origin: { location: { latLng: { latitude, longitude } } },
        destination: { location: { latLng: destination } },
        travelMode: 'DRIVE',
        polylineQuality: 'OVERVIEW',
      }),
    });
    if (!response.ok) return null;
    const route = (await response.json()).routes?.[0];
    if (!route?.polyline?.encodedPolyline) return null;
    return {
      points: decodePolyline(route.polyline.encodedPolyline),
      distanceMeters: route.distanceMeters,
      durationSeconds: Math.round(Number(route.duration.slice(0, -1))),
    };
  };
}

function decodePolyline(encoded) {
  let index = 0;
  let latitude = 0;
  let longitude = 0;
  const points = [];
  function delta() {
    let value = 0;
    let shift = 0;
    let chunk;
    do {
      if (index >= encoded.length || shift > 30) throw new Error('Invalid route polyline');
      chunk = encoded.charCodeAt(index++) - 63;
      value |= (chunk & 31) << shift;
      shift += 5;
    } while (chunk >= 32);
    return value & 1 ? ~(value >> 1) : value >> 1;
  }
  while (index < encoded.length) {
    latitude += delta();
    longitude += delta();
    points.push([latitude / 100_000, longitude / 100_000]);
  }
  return points;
}
