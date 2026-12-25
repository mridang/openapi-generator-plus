# typed: true

module Petstore::Client::Models
  module ReserveStockResponse
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Reservation)) }
    def self.as_reservation(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.reservation_variant?(arg0); end

    sig { params(arg0: Reservation).returns(Reservation) }
    def self.from_reservation(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(ReservationReceipt)) }
    def self.as_reservation_receipt(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.reservation_receipt_variant?(arg0); end

    sig { params(arg0: ReservationReceipt).returns(ReservationReceipt) }
    def self.from_reservation_receipt(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
