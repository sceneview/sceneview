<!-- category: Fixed -->
- `rememberCollaborativeSession` now uses the outgoing transport's own `closeTransportOnDispose` value when both arguments change together. Shared transports stay open and owned transports close after their session stops.
