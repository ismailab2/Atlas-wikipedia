const express = require("express");

const app = express();

const port = process.env.PORT || 3000;

app.get("/", (req, res) => {
    res.send("Hello World!");
});

if (require.main === module) {

    app.listen(port, "0.0.0.0", () => {
        console.log(`Application started on port ${port}`);
    });

}

module.exports = app;
