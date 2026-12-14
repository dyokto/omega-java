@id("app-may-read-orders")
permit (
  principal == Spiffe::"spiffe://omega.local/java/app",
  action == Action::"read",
  resource == HttpPath::"/api/orders"
);
