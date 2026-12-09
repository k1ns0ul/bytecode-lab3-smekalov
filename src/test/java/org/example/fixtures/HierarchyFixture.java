package org.example.fixtures;

public final class HierarchyFixture {
    public interface GenericContract<T> {
        void set(T value);
    }

    public interface ParentContract extends GenericContract<String> {
        CharSequence title();
    }

    public interface OtherContract {
        CharSequence title();
    }

    public abstract static class Parent implements ParentContract {
        private int parentField;

        void packageMethod() {
        }

        protected void inherited() {
        }

        public void overloaded(int value) {
        }

        public Number value() {
            return 0;
        }

        static void utility() {
        }

        private void hidden() {
        }
    }

    public abstract static class Middle extends Parent {
    }

    public static final class Child extends Middle implements OtherContract {
        private int childField;

        @Override
        public void set(String value) {
        }

        @Override
        public String title() {
            return "title";
        }

        @Override
        public Integer value() {
            return 0;
        }

        @Override
        protected void inherited() {
        }

        @Override
        void packageMethod() {
        }

        public void overloaded(String value) {
        }

        static void utility() {
        }

        public void hidden() {
        }
    }

    public enum Mode {
        BASIC
    }

    public record Item(int id) {
    }
}
