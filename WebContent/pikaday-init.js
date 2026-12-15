// Pikaday initialization extracted from the inline <script> block at the end of index.html.
var pickerFrom = new Pikaday(
{
    field: document.getElementById('datepickerfrom'),
    firstDay: 1,
    minDate: new Date(),
    maxDate: new Date(2020, 12, 31),
    yearRange: [2000, 2020],
    onSelect: function checkAvailability(selectedDate) {
                callAvailabilityChecker(selectedDate, document.getElementById('datepickerfrom'));
            }
});
var pickerTo = new Pikaday(
{
    field: document.getElementById('datepickerto'),
    firstDay: 1,
    minDate: new Date(),
    maxDate: new Date(2020, 12, 31),
    yearRange: [2000, 2020],
    onSelect: function checkAvailability(selectedDate) {
                callAvailabilityChecker(selectedDate, document.getElementById('datepickerto'));
            }
});
