<!-- category: Tests -->
- **The AR replay bench proves that the model is drawn.** It freezes the camera image, hides the model and compares the two pictures. It used to read the brightness of the area around the model, which is the floor's brightness when the model is missing. When ARCore's depth puts the room in front of the model, the bench says so and does not fail.
