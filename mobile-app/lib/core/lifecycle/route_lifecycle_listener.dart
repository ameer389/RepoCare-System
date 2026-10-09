import 'package:flutter/material.dart';

final RouteObserver<ModalRoute<void>> appRouteObserver =
    RouteObserver<ModalRoute<void>>();

class RouteLifecycleListener extends StatefulWidget {
  const RouteLifecycleListener({
    required this.child,
    super.key,
    this.onInitialVisible,
    this.onVisibleAgain,
    this.onHidden,
    this.onResumed,
    this.onPaused,
  });

  final Widget child;
  final VoidCallback? onInitialVisible;
  final VoidCallback? onVisibleAgain;
  final VoidCallback? onHidden;
  final VoidCallback? onResumed;
  final VoidCallback? onPaused;

  @override
  State<RouteLifecycleListener> createState() => _RouteLifecycleListenerState();
}

class _RouteLifecycleListenerState extends State<RouteLifecycleListener>
    with RouteAware, WidgetsBindingObserver {
  ModalRoute<void>? _route;
  bool _routeVisible = false;
  bool _appForeground = true;
  bool _initialVisibilityReported = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _appForeground =
        WidgetsBinding.instance.lifecycleState == null ||
        WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed;
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final nextRoute = ModalRoute.of<void>(context);
    if (identical(nextRoute, _route)) {
      return;
    }

    if (_route != null) {
      appRouteObserver.unsubscribe(this);
    }
    _route = nextRoute;
    if (nextRoute != null) {
      appRouteObserver.subscribe(this, nextRoute);
      _routeVisible = nextRoute.isCurrent;
      _reportInitialVisibility();
    }
  }

  void _reportInitialVisibility() {
    if (_initialVisibilityReported) {
      return;
    }
    _initialVisibilityReported = true;
    final onInitialVisible = widget.onInitialVisible;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _routeVisible && _appForeground) {
        onInitialVisible?.call();
      }
    });
  }

  @override
  void didPushNext() {
    _routeVisible = false;
    widget.onHidden?.call();
  }

  @override
  void didPopNext() {
    _routeVisible = true;
    if (_appForeground) {
      widget.onVisibleAgain?.call();
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    final isForeground = state == AppLifecycleState.resumed;
    if (isForeground == _appForeground) {
      return;
    }

    _appForeground = isForeground;
    if (!_routeVisible) {
      return;
    }
    if (isForeground) {
      widget.onResumed?.call();
    } else {
      widget.onPaused?.call();
    }
  }

  @override
  void dispose() {
    if (_route != null) {
      appRouteObserver.unsubscribe(this);
    }
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
