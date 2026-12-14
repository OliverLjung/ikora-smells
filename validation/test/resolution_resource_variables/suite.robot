*** Settings ***
Resource         res/helper.resource
Resource         res/clean.resource

*** Test Cases ***
V02 Name From A Variable File In A Resource With Unreadable Sibling Imports
    Run Named

V02b Name From A Variable File In A Resource Without Sibling Imports
    Run Named Clean
