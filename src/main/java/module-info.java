module LockDemo {
	requires java.desktop;
	requires java.sql;
	requires java.prefs;
	requires org.fife.RSyntaxTextArea;
	requires autocomplete;
	requires com.formdev.flatlaf;
	// Not used by the code, but required at run time: when the application runs on the
	// module path, Derby looks up its message bundles in these named modules. If the
	// Derby jars are on the class path instead, it reports errors without text, for
	// example "42X05 : [0] EMP" instead of "Table/View 'EMP' does not exist."
	requires org.apache.derby.engine;
	requires org.apache.derby.client;
	requires org.apache.derby.tools;
}
