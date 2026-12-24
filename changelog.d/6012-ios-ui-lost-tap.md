<!-- category: Tests -->
- **iOS UI tests survive a tap the simulator cuts short.** On a busy simulator the lift of a simulated tap can get lost: iOS then cancels the touch and the button never fires. The tests that open a screen with a tap now try a second time, once, and say so in the log. A control that does not work still fails.
