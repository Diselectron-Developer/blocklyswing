Libraries used ONLY by the tests (test/blocklyswing). The app itself needs none,
and these jars are not put into dist/blockly.jar.

junit-4.13.2.jar       JUnit 4.13.2        https://junit.org/junit4/   Eclipse Public License 1.0
hamcrest-core-1.3.jar  Hamcrest Core 1.3   http://hamcrest.org/        BSD 3-Clause License

They are referenced as files in nbproject/project.properties, so NetBeans
(8.2 or newer) needs no JUnit library or plugin set up: Test Project (Alt+F6).
