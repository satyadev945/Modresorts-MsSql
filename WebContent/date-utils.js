// Functions extracted from the inline <script> block in the head of index.html.
function showCurrentDate() {
    var dateObj = new Date();
    var locale = "en-us";
    var month = dateObj.toLocaleString(locale, { month: "short" }); //months from 1-12
    var day = dateObj.getUTCDate();
    var year = dateObj.getUTCFullYear();
    return document.write(day + ' ' + month + ' ' + year);
}
function displayDate(dateObj, elem) {
    var locale = "en-us";
    var month = dateObj.toLocaleString(locale, { month: "short" }); //months from 1-12
    var day = dateObj.getUTCDate();
    var year = dateObj.getUTCFullYear();
    elem.innerHTML = day + ' ' + month + ' ' + year;
}
