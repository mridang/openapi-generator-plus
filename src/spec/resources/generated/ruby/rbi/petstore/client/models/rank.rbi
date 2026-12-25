# typed: true

module Petstore::Client::Models
  class Rank
    LOW = T.let(T.unsafe(nil), Integer)
    MEDIUM = T.let(T.unsafe(nil), Integer)
    HIGH = T.let(T.unsafe(nil), Integer)
    VALUES = T.let(T.unsafe(nil), T::Array[Integer])

    sig { returns(T::Array[Integer]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(Integer)).returns(T.nilable(Integer)) }
    def self.validate!(arg0); end
  end
end
