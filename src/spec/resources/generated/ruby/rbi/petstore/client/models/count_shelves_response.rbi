# typed: true

module Petstore::Client::Models
  module CountShelvesResponse
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(ShelfCounts)) }
    def self.as_shelf_counts(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.shelf_counts_variant?(arg0); end

    sig { params(arg0: ShelfCounts).returns(ShelfCounts) }
    def self.from_shelf_counts(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
