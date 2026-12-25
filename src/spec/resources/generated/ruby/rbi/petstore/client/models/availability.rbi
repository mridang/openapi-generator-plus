# typed: true

module Petstore::Client::Models
  class Availability
    AVAILABLE = T.let(T.unsafe(nil), String)
    SOLD = T.let(T.unsafe(nil), String)
    ON_HOLD = T.let(T.unsafe(nil), String)
    OCLOCK = T.let(T.unsafe(nil), String)
    A_B = T.let(T.unsafe(nil), String)
    EQ = T.let(T.unsafe(nil), String)
    X = T.let(T.unsafe(nil), String)
    VALUES = T.let(T.unsafe(nil), T::Array[String])

    sig { returns(T::Array[String]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.validate!(arg0); end
  end
end
