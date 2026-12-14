*** Settings ***
Resource          res/absent.resource
*** Test Cases ***
P3 Resource Path That Does Not Exist Control
    Deep Step    a
